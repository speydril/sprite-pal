package app.spritepal.rear

import app.spritepal.rear.service.WakeRearAction

/**
 * Process-wide entry to the kit. In `Application.onCreate`:
 *
 *     RearKit.registry.register(MyPage()).register(MyAction)
 *
 * The built-in actions are registered already.
 */
object RearKit {
    val registry: RearRegistry = RearRegistry().register(WakeRearAction)
}
