package app.spritepal.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.spritepal.rear.RearConfig
import app.spritepal.rear.RearController
import app.spritepal.rear.RearKit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Debug-build-only driver, so the rear side can be exercised from a computer:
 *
 *   adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
 *       --es cmd <status|grant|start|stop|push|diag|remove-xiaomi|restore-xiaomi|action> \
 *       [--ei display <id>]   # override the rear display id (persisted; --ei display -1 clears)
 *       [--es config '<json>']
 *       [--es id <actionId>]  # for cmd action: run that registered action, e.g. camera or wake
 *       [--es arg <argument>] # ...with this argument, e.g. a key for notifications.dismiss
 *
 * Stand-ins for a chat app and a music player (see DebugSignals):
 *   --es cmd notify --es who <anna|masha|li|party|ben|pinned|all>   # post a sample notification
 *                                                     # (pinned cannot be cleared; the log shows each key)
 *   --es cmd cancel [--es who <id>]                          # remove one, or all
 *   --es cmd media-start [--es title T --es artist A]        # a playing media session, with a cover,
 *                        [--ez art false] [--ez seek false]  # length and a moving position
 *   --es cmd media-toggle | media-stop
 * Transport commands the session receives are logged as "session: play/pause/next/previous/seek <ms>".
 *
 * The config is a rear document ({"dimAfterMinutes":5,"gestures":{...},"pages":{"pet":{...}}})
 * or, as in older notes, the flat creature settings ({"spriteId":"0006","worldScale":4}), which
 * are read as the default page's. Results go to logcat under the tag SpritePal/Debug; what the
 * action did goes to SpritePal/Controller.
 *
 * The emulator has no camera for the camera action. A debug build opens a stand-in instead when
 * one is named: `adb shell setprop debug.spritepal.camera com.android.settings/.Settings`
 * (`setprop debug.spritepal.camera ""` to clear). Release builds ignore it.
 */
class DebugRearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if (intent.hasExtra("display")) {
            val id = intent.getIntExtra("display", -1)
            RearController.setDebugDisplayId(ctx, id.takeIf { it >= 0 })
            log("display override -> ${id.takeIf { it >= 0 } ?: "cleared"}")
        }
        val config = intent.getStringExtra("config")?.let { RearConfig.fromJson(it, RearKit.registry.defaultPageId) }
            ?: RearController.savedConfig(ctx)
        when (val cmd = intent.getStringExtra("cmd")) {
            "status" -> log("status: ${RearController.status(ctx)} running=${RearController.running.value}")
            "grant" -> log("requestPermission -> ${RearController.requestShizukuPermission(ctx)}")
            "start" -> RearController.start(ctx, config).also { log("start ${config.toJson()}") }
            "stop" -> RearController.stop(ctx).also { log("stop") }
            "push" -> RearController.pushConfig(ctx, config).also { log("push ${config.toJson()}") }
            "action" -> when (val id = intent.getStringExtra("id")) {
                null -> log("action: --es id <actionId> missing; registered: ${RearKit.registry.actions.map { it.id }}")
                else -> RearController.runAction(ctx, id, intent.getStringExtra("arg")).also {
                    log("action $id (available: ${RearKit.registry.action(id)?.isAvailable(ctx)})")
                }
            }
            "diag", "remove-xiaomi", "restore-xiaomi" -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        when (cmd) {
                            "diag" -> RearController.diagnostics(ctx).lines().forEach { log(it) }
                            "remove-xiaomi" -> log("remove-xiaomi: ${RearController.setXiaomiAside(ctx, true)}")
                            else -> log("restore-xiaomi: ${RearController.setXiaomiAside(ctx, false)}")
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
            "notify" -> when (val who = intent.getStringExtra("who") ?: "anna") {
                "all" -> DebugSignals.senderIds().forEach { log(DebugSignals.notify(ctx, it)) }
                else -> log(DebugSignals.notify(ctx, who))
            }
            "cancel" -> log(DebugSignals.cancel(ctx, intent.getStringExtra("who")))
            "media-start" -> log(
                DebugSignals.mediaStart(
                    ctx, intent.getStringExtra("title"), intent.getStringExtra("artist"),
                    art = intent.getBooleanExtra("art", true), seek = intent.getBooleanExtra("seek", true),
                ),
            )
            "media-toggle" -> log(DebugSignals.mediaToggle())
            "media-stop" -> log(DebugSignals.mediaStop())
            null -> Unit
            else -> log("unknown cmd $cmd")
        }
    }

    private fun log(s: String) = Log.i("SpritePal/Debug", s)

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
