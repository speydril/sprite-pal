package app.spritepal.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.spritepal.data.PetConfig
import app.spritepal.rear.RearController
import app.spritepal.rear.ShizukuBridge
import kotlinx.coroutines.launch

/**
 * Debug-build-only driver, so the system half can be exercised before the settings UI exists:
 *
 *   adb shell am broadcast -n app.spritepal/.debug.DebugRearReceiver -a app.spritepal.debug.REAR \
 *       --es cmd <status|grant|start|stop|push|diag|remove-xiaomi|restore-xiaomi> \
 *       [--ei display <id>]   # override the rear display id (persisted; --ei display -1 clears)
 *       [--es config '<json>']
 *
 * Results go to logcat under the tag SpritePal/Debug.
 */
class DebugRearReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        if (intent.hasExtra("display")) {
            val id = intent.getIntExtra("display", -1)
            RearController.setDebugDisplayId(ctx, id.takeIf { it >= 0 })
            log("display override -> ${id.takeIf { it >= 0 } ?: "cleared"}")
        }
        val config = intent.getStringExtra("config")?.let { PetConfig.fromJson(it) } ?: RearController.lastConfig(ctx)
        when (val cmd = intent.getStringExtra("cmd")) {
            "status" -> log("status: ${RearController.status(ctx)} running=${RearController.running.value}")
            "grant" -> log("requestPermission -> ${ShizukuBridge.requestPermission()}")
            "start" -> RearController.start(ctx, config).also { log("start $config") }
            "stop" -> RearController.stop(ctx).also { log("stop") }
            "push" -> RearController.pushConfig(ctx, config).also { log("push $config") }
            "diag", "remove-xiaomi", "restore-xiaomi" -> {
                val pending = goAsync()
                RearController.scope.launch {
                    try {
                        when (cmd) {
                            "diag" -> RearController.diagnostics(ctx).lines().forEach { log(it) }
                            "remove-xiaomi" -> log("remove-xiaomi: ${RearController.removeXiaomiRearApp()}")
                            else -> log("restore-xiaomi: ${RearController.restoreXiaomiRearApp()}")
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
            null -> Unit
            else -> log("unknown cmd $cmd")
        }
    }

    private fun log(s: String) = Log.i("SpritePal/Debug", s)
}
