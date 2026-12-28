@file:JvmName("MainKt")

package lamp.emulator

import lamp.core.emulator.EmulatorLogEntry
import lamp.core.emulator.LampEmulatorServer
import lamp.core.emulator.LampStateMachine
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess

private const val USAGE = """Usage: lamp-emulator [options]

UDP emulator of a 16x16 Wi-Fi lamp running gunner47 v2 firmware (port 8888 by default).

Options:
  --port N              UDP port to listen on (default 8888, 1..65535)
  --bind HOST           Address to bind (default 127.0.0.1; use 0.0.0.0 for LAN discovery)
  --loss P              Packet loss percent for requests and replies, 0..100 (default 0)
  --delay MS            Delay before every reply, milliseconds (default 0)
  --jitter MS           Extra random reply delay in 0..MS, milliseconds (default 0)
  --reset-on-list3      LIST3 resets all effect settings to factory defaults (default)
  --no-reset-on-list3   LIST3 is answered but does not reset settings
  --seed N              Random seed for deterministic loss/jitter/favorites (default 1)
  --help, -h            Show this help and exit

Commands are logged one line per received command: timestamp, command and reply size.
Stdin EOF or Ctrl+C stops the emulator."""

internal data class EmulatorOptions(
    val port: Int = 8888,
    val bindHost: String = "127.0.0.1",
    val lossPercent: Double = 0.0,
    val delayMs: Long = 0L,
    val jitterMs: Long = 0L,
    val resetOnList3: Boolean = true,
    val seed: Long = 1L,
)

/** Parses plain `--name value` / `--name=value` CLI arguments. Throws [IllegalArgumentException] on bad input. */
internal fun parseArgs(args: List<String>): EmulatorOptions {
    var o = EmulatorOptions()
    var i = 0
    while (i < args.size) {
        val arg = args[i]
        val eq = arg.indexOf('=')
        val hasInline = arg.startsWith("--") && eq > 0
        val name = if (hasInline) arg.substring(0, eq) else arg
        val inline = if (hasInline) arg.substring(eq + 1) else null
        fun value(): String {
            if (inline != null) return inline
            if (i + 1 >= args.size) throw IllegalArgumentException("$name requires a value")
            i++
            return args[i]
        }
        when (name) {
            "--port" -> {
                val v = value().toIntOrNull() ?: throw IllegalArgumentException("--port expects an integer")
                if (v !in 1..65535) throw IllegalArgumentException("--port must be 1..65535")
                o = o.copy(port = v)
            }
            "--bind" -> {
                val v = value()
                if (v.isBlank()) throw IllegalArgumentException("--bind expects a host address")
                o = o.copy(bindHost = v)
            }
            "--loss" -> {
                val v = value().toDoubleOrNull() ?: throw IllegalArgumentException("--loss expects a number 0..100")
                if (v.isNaN() || v < 0.0 || v > 100.0) throw IllegalArgumentException("--loss must be 0..100")
                o = o.copy(lossPercent = v)
            }
            "--delay" -> {
                val v = value().toLongOrNull() ?: throw IllegalArgumentException("--delay expects milliseconds")
                if (v < 0) throw IllegalArgumentException("--delay must be >= 0")
                o = o.copy(delayMs = v)
            }
            "--jitter" -> {
                val v = value().toLongOrNull() ?: throw IllegalArgumentException("--jitter expects milliseconds")
                if (v < 0) throw IllegalArgumentException("--jitter must be >= 0")
                o = o.copy(jitterMs = v)
            }
            "--reset-on-list3" -> {
                if (inline != null) throw IllegalArgumentException("--reset-on-list3 takes no value")
                o = o.copy(resetOnList3 = true)
            }
            "--no-reset-on-list3" -> {
                if (inline != null) throw IllegalArgumentException("--no-reset-on-list3 takes no value")
                o = o.copy(resetOnList3 = false)
            }
            "--seed" -> {
                val v = value().toLongOrNull() ?: throw IllegalArgumentException("--seed expects an integer")
                o = o.copy(seed = v)
            }
            else -> throw IllegalArgumentException("unknown option: $arg")
        }
        i++
    }
    return o
}

/**
 * Prints one line per received command: `[HH:mm:ss.SSS] <command> -> <reply bytes>` (or `no reply` / `request dropped`).
 * Uses the server's [LampEmulatorServer] exchange hook so the reply size always belongs to the exact request.
 */
internal class CommandLogger(
    private val sink: (String) -> Unit = { println(it) },
) : AutoCloseable {
    private val lock = Any()
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneId.systemDefault())

    fun onExchange(request: String, reply: String?, remotePort: Int) {
        val text = sanitize(request)
        val suffix = if (reply == null) "no reply" else "${reply.toByteArray(Charsets.UTF_8).size} bytes"
        emit("[${ts(System.currentTimeMillis())}] $text -> $suffix")
    }

    fun onLog(e: EmulatorLogEntry) {
        if (e.direction == "in" && e.dropped) {
            emit("[${ts(e.timeMs)}] ${sanitize(e.text)} -> request dropped")
        }
    }

    private fun emit(line: String) {
        synchronized(lock) { sink(line) }
    }

    private fun ts(timeMs: Long): String = timeFmt.format(Instant.ofEpochMilli(timeMs))

    private fun sanitize(raw: String): String {
        val s = raw.replace('\n', ' ').replace('\r', ' ').trim()
        return if (s.length > 160) s.take(160) + "..." else s
    }

    override fun close() {
    }
}

fun main(args: Array<String>) {
    if (args.any { it == "--help" || it == "-h" }) {
        println(USAGE)
        return
    }
    val opts = try {
        parseArgs(args.toList())
    } catch (e: IllegalArgumentException) {
        System.err.println("Error: ${e.message}")
        System.err.println(USAGE)
        exitProcess(2)
    }

    val logger = CommandLogger()
    val machine = LampStateMachine(seed = opts.seed, resetOnList3 = opts.resetOnList3)
    val server = try {
        LampEmulatorServer(
            bindHost = opts.bindHost,
            port = opts.port,
            lossRate = opts.lossPercent / 100.0,
            delayMs = opts.delayMs,
            jitterMs = opts.jitterMs,
            seed = opts.seed,
            machine = machine,
            onLog = logger::onLog,
            onExchange = logger::onExchange,
        )
    } catch (e: Throwable) {
        logger.close()
        System.err.println("Error: cannot bind ${opts.bindHost}:${opts.port}: ${e.message}")
        exitProcess(1)
    }
    Runtime.getRuntime().addShutdownHook(Thread {
        try { server.close() } catch (_: Throwable) {}
        try { logger.close() } catch (_: Throwable) {}
    })
    server.start()
    println(
        "Lamp emulator listening on ${opts.bindHost}:${server.localPort} " +
            "(loss=${opts.lossPercent}%, delay=${opts.delayMs}ms, jitter=${opts.jitterMs}ms, " +
            "reset-on-list3=${if (opts.resetOnList3) "on" else "off"}, seed=${opts.seed})"
    )
    System.out.flush()
    // Run until stdin reaches EOF; Ctrl+C is handled by the shutdown hook.
    try {
        while (true) {
            if (System.`in`.read() == -1) break
        }
    } catch (_: Throwable) {
    }
    server.close()
    logger.close()
}
