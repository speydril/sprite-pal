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

    /**
     * [action] is what the registry has under the requested id (null: nothing); [available] what
     * its [RearAction.isAvailable] says. [shellReady] matters only for actions that
     * [RearAction.needsShell]. [argument] came across the process boundary with the request; a
     * bad one ([argumentOk]) refuses the whole request rather than running it without.
     */
    fun decide(action: RearAction?, available: Boolean, panelOn: Boolean, shellReady: Boolean, argument: String? = null): Decision = when {
        action == null -> Decision.Skip("unknown action")
        !argumentOk(argument) -> Decision.Skip("refused, bad argument")
        !available -> Decision.Skip("skipped, not available on this device")
        !panelOn -> Decision.Skip("skipped, the panel is off")
        !shellReady && action.needsShell -> Decision.Skip("skipped, Shizuku is not ready")
        else -> Decision.Run(action)
    }

    /**
     * None, or 1..[RearAction.MAX_ARGUMENT_LENGTH] characters, not blank, without control
     * characters or a broken surrogate pair. Anything else did not come from a page asking
     * properly.
     */
    fun argumentOk(argument: String?): Boolean {
        if (argument == null) return true
        if (argument.isEmpty() || argument.length > RearAction.MAX_ARGUMENT_LENGTH || argument.isBlank()) return false
        var i = 0
        while (i < argument.length) {
            val c = argument[i]
            when {
                Character.isISOControl(c) -> return false
                Character.isHighSurrogate(c) -> if (i + 1 < argument.length && Character.isLowSurrogate(argument[i + 1])) i++ else return false
                Character.isLowSurrogate(c) -> return false
            }
            i++
        }
        return true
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

        override fun lendRear(guests: Set<String>, onReturn: (suspend (RearActionScope) -> String)?) {
            val scope = this
            watchdog.lend.start(SystemClock.elapsedRealtime(), guests, onReturn?.let { f -> { f(scope) } })
            RearLog.record("lend: rear display lent to ${guests.sorted().joinToString()}")
        }
    }

    /** Runs [id] with [argument] (as received; checked here). The argument is never logged. */
    suspend fun run(id: String, argument: String? = null) = mutex.withLock {
        val action = RearKit.registry.action(id)
        val available = action != null && runCatching { action.isAvailable(context) }.getOrDefault(false)
        val decision = ActionDispatch.decide(action, available, PanelState.isOn(context), ShizukuBridge.isGranted(), argument)
        val outcome = when (decision) {
            is ActionDispatch.Decision.Skip -> decision.reason
            is ActionDispatch.Decision.Run -> try {
                decision.action.run(scope, argument)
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
