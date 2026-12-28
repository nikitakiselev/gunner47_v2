package lamp.core.queue

import lamp.core.protocol.CommandGuard
import lamp.core.protocol.Protocol

sealed interface Expectation {
    data object Curr : Expectation
    data object Alarms : Expectation
    data object Timer : Expectation
    data object Favorites : Expectation
    data class Echo(val text: String) : Expectation
    data object Sets : Expectation
}

/** Local ownership only: the firmware's parameter packets have no effect-id field. */
data class EffectOwner(val id: Int, val generation: Long)

data class LampCommand(
    val text: String,
    val expect: Expectation,
    val label: String = "",
    val onSuccess: ((String) -> Unit)? = null,
    val onFailure: (() -> Unit)? = null,
    /** Called right before every physical transmit (including retries). */
    val onStart: (() -> Unit)? = null,
    val accepts: ((String) -> Boolean)? = null,
    val timeoutOverrideMs: Long? = null,
    val attemptLimit: Int? = null,
    val owner: EffectOwner? = null,
)

/**
 * Single command queue: one packet in flight, next one is sent after a reply or after [timeoutMs], up to [maxAttempts] tries.
 * Pure state machine driven by [tick] (time) and [onPacket] (incoming datagrams), so tests can run it on a virtual clock.
 */
class CommandQueue(
    val timeoutMs: Long = 400L,
    val maxAttempts: Int = 3,
    private val deferredSend: Boolean = false,
    private val send: (String) -> Unit,
) {
    /** Identity for one attempt. The asynchronous transport must claim it before socket I/O. */
    class DispatchTicket internal constructor()
    var dispatchTicket: DispatchTicket? = null
        private set
    private var dispatched = false

    internal fun dispatchIfCurrent(ticket: DispatchTicket, now: Long, sendNow: () -> Unit): Boolean {
        if (ticket !== dispatchTicket || dispatched) return false
        val cmd = current ?: return false
        lastSentAt = now
        dispatched = true
        recordTransmit(cmd)
        sendNow()
        return true
    }

    private val pending = ArrayDeque<LampCommand>()
    private var current: LampCommand? = null
    private var attempts = 0
    private var lastSentAt = 0L
    private var setsIds = HashSet<Int>()
    private var setsText = StringBuilder()
    var totalTransmits = 0L
        private set
    var totalFailures = 0L
        private set
    private val sent = ArrayDeque<String>()
    private val failed = ArrayDeque<String>()
    val sentLog: List<String> get() = sent.toList()
    val failedLog: List<String> get() = failed.toList()
    private fun record(buffer: ArrayDeque<String>, text: String) {
        if (buffer.size == 256) buffer.removeFirst()
        buffer.addLast(text)
    }

    val isIdle: Boolean get() = current == null && pending.isEmpty()
    val inFlight: LampCommand? get() = current

    fun enqueue(cmd: LampCommand) {
        val err = CommandGuard.checkPacket(cmd.text)
        if (err != null) throw IllegalArgumentException(err)
        pending.addLast(cmd)
    }

    /** Enqueues ahead of every pending command (still behind the one in flight). Used for urgent DRAWOFF. */
    fun enqueueFront(cmd: LampCommand) {
        val err = CommandGuard.checkPacket(cmd.text)
        if (err != null) throw IllegalArgumentException(err)
        pending.addFirst(cmd)
    }

    /** Drops pending (not in-flight) commands whose label is in [labels]. Returns how many were dropped. */
    fun dropPending(labels: Set<String>): Int {
        if (labels.isEmpty()) return 0
        val before = pending.size
        val kept = pending.filter { it.label !in labels }
        pending.clear()
        pending.addAll(kept)
        return before - pending.size
    }

    internal fun hasOwner(owner: EffectOwner) =
        current?.owner == owner || pending.any { it.owner == owner }

    /** Revoke obsolete work without running failure callbacks or starting the next command. */
    internal fun cancelOwner(owner: EffectOwner) {
        pending.removeAll { it.owner == owner }
        if (current?.owner == owner) {
            current = null
            dispatchTicket = null
        }
    }

    fun clear() {
        dispatchTicket = null
        pending.clear()
        current = null
        attempts = 0
        setsIds.clear()
        setsText.setLength(0)
    }

    fun tick(now: Long) {
        if (current == null) {
            startNext(now)
            return
        }
        val command = checkNotNull(current)
        val timeout = command.timeoutOverrideMs ?: timeoutMs
        val limit = command.attemptLimit ?: maxAttempts
        // Work waiting on the sender is not a UDP attempt. Give it a bounded dispatch window;
        // after physical send, a full reply timeout starts at the socket boundary.
        val deadline = if (dispatched) timeout else timeout * limit
        if (now - lastSentAt >= deadline) {
            if (dispatched && attempts < limit) {
                attempts++
                lastSentAt = now
                transmit(current!!)
            } else {
                val failed = current!!
                dispatchTicket = null
                current = null
                totalFailures++
                record(this.failed, failed.text)
                failed.onFailure?.invoke()
                startNext(now)
            }
        }
    }

    private fun startNext(now: Long) {
        if (current != null) return
        val next = pending.removeFirstOrNull() ?: return
        current = next
        attempts = 1
        lastSentAt = now
        setsIds.clear()
        setsText.setLength(0)
        transmit(next)
    }

    private fun transmit(cmd: LampCommand) {
        dispatchTicket = DispatchTicket()
        dispatched = !deferredSend
        if (dispatched) recordTransmit(cmd)
        send(cmd.text)
    }

    private fun recordTransmit(cmd: LampCommand) {
        cmd.onStart?.invoke()
        totalTransmits++
        record(sent, cmd.text)
    }

    /** Feeds an incoming datagram; returns true if it completed the in-flight command. */
    fun onPacket(raw: String, now: Long): Boolean {
        val cmd = current ?: return false
        if (!dispatched) return false
        val text = raw.trim()
        if (text.isEmpty()) return false
        val ok = when (val e = cmd.expect) {
            is Expectation.Curr -> Protocol.parseCurrent(text) != null
            is Expectation.Alarms -> Protocol.parseAlarms(text) != null
            is Expectation.Timer -> Protocol.parseTimer(text) != null
            is Expectation.Favorites -> Protocol.parseFavorites(text) != null
            is Expectation.Echo -> text == e.text.trim()
            is Expectation.Sets -> {
                val block = Protocol.parseSetsBlock(text)
                if (block.isEmpty()) return false
                val countBefore = setsIds.size
                for ((id, s) in block) {
                    if (!setsIds.add(id)) continue
                    setsText.append(id).append(';').append(s.brightness).append(';').append(s.speed).append(';').append(s.scale).append('\n')
                }
                if (setsIds.size >= Protocol.EFFECT_COUNT) {
                    complete(cmd, setsText.toString(), now)
                    return true
                }
                // Retransmitted duplicate rows neither grow the buffer nor postpone the timeout.
                if (setsIds.size > countBefore) lastSentAt = now
                return false
            }
        }
        if (ok && cmd.accepts?.invoke(text) != false) {
            complete(cmd, text, now)
            return true
        }
        return false
    }

    private fun complete(cmd: LampCommand, text: String, now: Long) {
        current = null
        dispatchTicket = null
        cmd.onSuccess?.invoke(text)
        startNext(now)
    }
}
