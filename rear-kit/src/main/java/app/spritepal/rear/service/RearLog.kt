package app.spritepal.rear.service

import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** The main process's recent rear-panel events: logcat plus the last few for diagnostics. */
internal object RearLog {
    private const val TAG = "SpritePal/Controller"
    private const val KEEP = 30
    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun record(message: String) {
        Log.i(TAG, message)
        synchronized(lines) {
            lines.addLast("${time.format(Date())} $message")
            while (lines.size > KEEP) lines.removeFirst()
        }
    }

    fun snapshot(): List<String> = synchronized(lines) { lines.toList() }
}
