package app.spritepal.rear.shell

import android.util.Log
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs one command as an argv list (no `sh -c`), so nothing passed in is ever interpreted by a
 * shell. Returns stdout and stderr merged, or a one-line "Error:"/"timeout:" description. Never
 * throws.
 */
internal object ArgvRunner {
    private const val TAG = "SpritePal/Shell"
    private const val TIMEOUT_S = 10L

    fun run(vararg argv: String): String {
        val line = ShellParsers.commandLine(argv.toList())
        return try {
            val p = ProcessBuilder(*argv).redirectErrorStream(true).start()
            val out = AtomicReference("")
            val reader = Thread { runCatching { out.set(p.inputStream.bufferedReader().readText()) } }
            reader.start()
            val done = p.waitFor(TIMEOUT_S, TimeUnit.SECONDS)
            if (!done) p.destroyForcibly()
            reader.join(1000)
            Log.d(TAG, "$ $line -> ${if (done) p.exitValue() else "timeout"}")
            if (!done) "timeout: $line" else out.get()
        } catch (e: Exception) {
            Log.w(TAG, "$ $line failed", e)
            "Error: ${e.javaClass.simpleName}: ${e.message}"
        }
    }
}
