package app.spritepal.rear.service

import android.content.Context
import android.os.SystemClock
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope
import app.spritepal.rear.RearKit
import app.spritepal.rear.shell.IRearService
import app.spritepal.rear.shell.ShizukuBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether an action request is carried out. Pure, so it can be unit-tested. */
internal object ActionDispatch {
    sealed interface Decision {
        data class Run(val action: RearAction) : Decision
        data class Skip(val reason: String) : Decision
    }

    /** [action] is what the registry has under the requested id (null: nothing). */
    fun decide(action: RearAction?, panelOn: Boolean, shellReady: Boolean): Decision = when {
        action == null -> Decision.Skip("unknown action")
        !panelOn -> Decision.Skip("skipped, the panel is off")
        !shellReady -> Decision.Skip("skipped, Shizuku is not ready")
        else -> Decision.Run(action)
    }
}

/**
 * Runs [RearAction]s requested from the rear display, in the main process, one at a time (a
 * second swipe waits for the first action instead of racing it).
 */
internal class ActionRunner(private val context: Context, private val watchdog: Watchdog) {

    private val mutex = Mutex()

    private val scope = object : RearActionScope {
        override val context: Context get() = this@ActionRunner.context
        override val displayId: Int get() = PanelState.displayId(context)

        override suspend fun shell(call: (IRearService) -> String): Result<String> =
            ShizukuBridge.call(context) { if (watchdog.stillOn()) call(it) else STOPPED }
                .mapCatching { if (it == STOPPED) throw IllegalStateException("the panel was stopped") else it }

        override fun lendRear() {
            watchdog.lend.start(SystemClock.elapsedRealtime())
        }
    }

    suspend fun run(id: String) = mutex.withLock {
        val decision = ActionDispatch.decide(RearKit.registry.action(id), PanelState.isOn(context), ShizukuBridge.isGranted())
        val outcome = when (decision) {
            is ActionDispatch.Decision.Skip -> decision.reason
            is ActionDispatch.Decision.Run -> try {
                decision.action.run(scope)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "failed: $e"
            }
        }
        RearLog.record("action $id: $outcome")
    }

    private companion object {
        const val STOPPED = "action: stopped, call skipped"
    }
}
