package lamp.app

import lamp.core.protocol.ColorOrder
import lamp.core.protocol.Commands

/** The journal changes only after a successful durable save. A failed delete is safe to retry. */
internal class DrawingExitJournal(initial: Set<String>, private val save: (Set<String>) -> Boolean) {
    var entries = initial.toSet()
        private set

    fun mark(key: String) = replace(entries + key)
    fun clear(key: String) = replace(entries - key)

    private fun replace(next: Set<String>): Boolean {
        if (next == entries) return true
        if (!save(next)) return false
        entries = next
        return true
    }
}

/** A single acknowledged drawing stream. A session generation fences late UDP callbacks on every edge. */
internal class DrawingStream(
    private val send: (String, String, (Boolean) -> Unit) -> Unit,
    private val dropPending: () -> Unit,
    private val sendOff: ((Boolean) -> Unit) -> Unit,
    private val failed: (String) -> Unit,
    private val activeChanged: (Boolean) -> Unit,
    private val journal: DrawingExitJournal,
    private val pendingChanged: (Set<String>) -> Unit = {},
) {
    private var generation = 0L
    private var started = false
    private var active = false
    private var busy = false
    private var endpoint: String? = null
    private var ownsDrawingMark = false
    private var needsOff = false
    private var offInFlight = false
    private var offToken = 0L
    private val jobs = ArrayDeque<((() -> Unit) -> Unit)>()
    private var cancelBatch: (() -> Unit)? = null
    private var batch = false

    private var switchWhenOff: (() -> Unit)? = null

    fun beforeSwitch(change: () -> Unit) {
        if (!started && !needsOff) { change(); return }
        switchWhenOff = change
        if (started) leave() else retryOff()
    }

    fun enter() {
        if (endpoint == null || switchWhenOff != null) return
        if (started) return
        started = true
        ++generation
        if (needsOff) retryOff() else requestOn()
    }

    private fun requestOn() {
        val key = endpoint ?: return
        // A crash even between send and acknowledgement must leave a recoverable exit for this lamp.
        if (!journal.mark(key)) {
            stopWork()
            failed("Не удалось сохранить адрес лампы для выхода из рисования. Режим не включён")
            return
        }
        ownsDrawingMark = true
        publishPending()
        val gen = generation
        send(Commands.drawOn(), "DRAWON") { ok ->
            if (generation == gen && started) {
                active = ok
                activeChanged(ok)
                if (ok) pump() else {
                    failed("Лампа не подтвердила режим рисования")
                    leave()
                }
            }
        }
    }

    private fun stopWork() {
        ++generation
        started = false
        active = false
        activeChanged(false)
        busy = false
        jobs.clear()
        cancelBatch?.invoke()
        cancelBatch = null
        batch = false
    }

    private fun publishPending() {
        val key = endpoint
        pendingChanged(if (ownsDrawingMark && key != null) journal.entries - key else journal.entries)
    }

    fun leave() {
        if (!started) return
        stopWork()
        dropPending()
        ownsDrawingMark = false
        publishPending()
        needsOff = true
        retryOff()
    }

    /** Bind after draining the old link. Its debt survives both endpoint changes and process death. */
    fun bindEndpoint(key: String?) {
        ++offToken
        offInFlight = false
        switchWhenOff = null
        stopWork()
        ownsDrawingMark = false
        endpoint = key
        needsOff = key != null && key in journal.entries
        publishPending()
    }

    /** Retain the existing connection safety OFF, using the same ordered acknowledgement path. */
    fun onConnect() {
        if (endpoint == null || started) return
        needsOff = true
        retryOff()
    }

    fun retryOff() {
        val key = endpoint ?: return
        if (!needsOff || offInFlight) return
        val token = ++offToken
        offInFlight = true
        sendOff { ack ->
            if (offToken == token && endpoint == key && offInFlight) {
                offInFlight = false
                val confirmed = ack && journal.clear(key)
                needsOff = !confirmed
                publishPending()
                if (!ack) failed("Лампа не подтвердила выход из режима рисования")
                else if (!confirmed) failed("Не удалось сохранить подтверждение выхода. Повторим проверку")
                val change = switchWhenOff
                switchWhenOff = null
                if (change != null) change()
                else if (started && confirmed) requestOn()
                else if (started) stopWork()
            }
        }
    }

    private fun safeSend(command: String, label: String, reply: (Boolean) -> Unit) {
        val gen = generation
        send(command, label) { ok -> if (gen == generation && started && active) reply(ok) }
    }

    private fun submit(job: (() -> Unit) -> Unit) {
        if (!started) return
        jobs.addLast(job)
        pump()
    }

    private fun pump() {
        if (!active || busy) return
        val next = jobs.removeFirstOrNull() ?: return
        val gen = generation
        busy = true
        next { if (gen == generation) { busy = false; pump() } }
    }

    private fun point(x: Int, y: Int, rgb: Int, order: ColorOrder, reply: (Boolean) -> Unit) {
        val col = Commands.color(rgb ushr 16 and 255, rgb ushr 8 and 255, rgb and 255, order)
        fun attempt(retry: Boolean) {
            safeSend(col, "COL") { colored ->
                if (!colored) {
                    if (retry) attempt(false) else reply(false)
                } else safeSend(Commands.pixel(x, y), "DRW") { drawn ->
                    if (!drawn && retry) attempt(false) else reply(drawn)
                }
            }
        }
        attempt(true)
    }

    fun stroke(x: Int, y: Int, rgb: Int, order: ColorOrder) = submit { done ->
        point(x, y, rgb, order) { ok ->
            if (!ok) failed("Лампа не подтвердила точку")
            done()
        }
    }

    fun clear() = submit { done ->
        safeSend(Commands.clearCanvas(), "CLR") {
            if (!it) failed("Лампа не подтвердила очистку")
            done()
        }
    }

    data class Pixel(val x: Int, val y: Int, val rgb: Int)

    /** Calibration overwrites only nine central pixels; its cleanup must not erase the rest of the image. */
    fun restoreCenter(pixels: List<Int>, order: ColorOrder, result: (Boolean) -> Unit): Boolean {
        require(pixels.size == 256)
        val restore = (6..8).flatMap { y -> (6..8).map { x -> Pixel(x, y, pixels[y * 16 + x]) } }
        return frame(restore, order, false, {}, result)
    }

    /** A frame (including the empty frame) starts with CLR. A calibration overlay never clears first. */
    fun frame(points: List<Pixel>, order: ColorOrder, clearFirst: Boolean,
              progress: (Int) -> Unit, result: (Boolean) -> Unit): Boolean {
        if (!started || batch) return false
        batch = true
        cancelBatch = { result(false) }
        submit { done ->
            var index = 0
            fun finish(ok: Boolean) {
                cancelBatch = null
                batch = false
                if (ok) progress(100)
                result(ok)
                done()
            }
            fun next() {
                if (index == points.size) { finish(true); return }
                val p = points[index]
                point(p.x, p.y, p.rgb, order) { ok ->
                    if (!ok) finish(false)
                    else { index++; if (index < points.size) progress(index * 100 / points.size); next() }
                }
            }
            if (clearFirst) safeSend(Commands.clearCanvas(), "CLR") { if (it) next() else finish(false) }
            else next()
        }
        return true
    }
}
