package app.spritepal.rear.service

import app.spritepal.rear.R
import app.spritepal.rear.RearAction
import app.spritepal.rear.RearActionScope

/**
 * Built-in: lights the rear display (only that one). Trivial on purpose: it is the action that
 * proves the whole path, gesture in the `:rear` process -> main process -> shell, end to end.
 */
internal object WakeRearAction : RearAction {
    const val ID = "wake"

    override val id = ID
    override val labelRes = R.string.rear_action_wake

    override suspend fun run(scope: RearActionScope): String =
        scope.shell { it.wake(scope.displayId) }.getOrElse { "failed: ${it.message}" }
}
