package app.spritepal.rear

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.MotionEvent
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import app.spritepal.data.PetConfig
import app.spritepal.render.PetView
import app.spritepal.service.PanelService
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Full-screen pet on the rear panel. Runs in its own ":rear" process (sharing a process with
 * the front UI made the panel go dark when the app was backgrounded, per Magic Rear).
 *
 * It never decides where it lives: if the system hoists it to the main display (keyguard), it
 * keeps drawing and asks [PanelService] to put it back.
 */
class RearActivity : Activity() {

    private lateinit var petView: PetView
    private val handler = Handler(Looper.getMainLooper())
    private var config = PetConfig()
    private var configApplied = false
    private var dimmed = false
    private val dimRunnable = Runnable { setDimmed(true) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_CONFIG -> intent.getStringExtra(EXTRA_CONFIG)?.let { applyConfig(PetConfig.fromJson(it), "broadcast") }
                ACTION_STOP -> finishAndRemoveTask()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setupWindow(window)
        applyDisplayPolicy()
        petView = PetView(this).apply {
            setBackgroundColor(Color.BLACK)
            setRearFacing(true)
            onInteraction = { onTouched() }
        }
        setContentView(petView)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(ACTION_CONFIG)
            addAction(ACTION_STOP)
        }, RECEIVER_NOT_EXPORTED)
        applyGeometry()
        // An intent without the extra (a re-creation, or a start by anything but our shell
        // service) used to show the bare defaults until the real config arrived.
        val (initial, source) = RearLaunchConfig.choose(
            intent?.getStringExtra(EXTRA_CONFIG), lastShown,
        ) { RearController.lastConfig(this) }
        applyConfig(initial, source.name.lowercase())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val json = intent.getStringExtra(EXTRA_CONFIG) ?: return
        // Only adopt intents that carry a config, so a later re-creation still finds one.
        setIntent(intent)
        applyConfig(PetConfig.fromJson(json), "new intent")
    }

    override fun onStart() {
        super.onStart()
        hideSystemBars()
        applyDisplayPolicy()
        checkPlacement()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Moving between displays arrives here (size/density are in configChanges).
        applyDisplayPolicy()
        applyGeometry()
        checkPlacement()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Undim on any touch, independent of whether the view reports onInteraction.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onTouched()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        handler.removeCallbacks(dimRunnable)
        runCatching { unregisterReceiver(receiver) }
        super.onDestroy()
    }

    private fun applyConfig(c: PetConfig, source: String) {
        lastShown = c
        if (configApplied && c == config) return // the same config delivered twice: nothing to do
        Log.i(TAG, "config ($source) ${c.toJson()}")
        configApplied = true
        config = c
        petView.setConfig(c)
        onTouched()
    }

    /** Window settings that depend on which display the activity is on right now. */
    private fun applyDisplayPolicy() {
        val d = display
        if (d == null) {
            // Unknown display: keep the old always-on behaviour rather than let the rear sleep.
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            return
        }
        val onDefault = d.displayId == Display.DEFAULT_DISPLAY
        if (RearWindowPolicy.keepScreenOn(onDefault)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun applyGeometry() {
        val d = display ?: return
        if (d.displayId == Display.DEFAULT_DISPLAY) {
            petView.setKeepOut(0, 0) // hoisted to the front: rear keep-outs do not apply here
            return
        }
        val g = RearGeometry.read(d)
        Log.i(TAG, "display ${d.displayId} geometry $g")
        petView.setKeepOut(g.lensRightPx, g.backBandPx)
    }

    private fun onTouched() {
        if (dimmed) setDimmed(false)
        handler.removeCallbacks(dimRunnable)
        if (config.dimAfterMinutes > 0) handler.postDelayed(dimRunnable, config.dimAfterMinutes * 60_000L)
    }

    private fun setDimmed(dim: Boolean) {
        dimmed = dim
        // UNVERIFIED on HyperOS: whether a window brightness override on the rear display dims
        // that panel (rather than being ignored or applied to the front).
        window.attributes = window.attributes.apply {
            screenBrightness = if (dim) DIM_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        petView.setDimmed(dim)
    }

    private fun checkPlacement() {
        if (display?.displayId != Display.DEFAULT_DISPLAY) return
        // Off the rear (keyguard hoist or a system move). Ask the watchdog to act now instead
        // of on its next tick. Harmless if the service is not running.
        runCatching {
            startService(Intent(this, PanelService::class.java).setAction(PanelService.ACTION_CHECK))
        }.onFailure { Log.w(TAG, "could not poke PanelService: $it") }
    }

    private fun setupWindow(w: Window) {
        // Without KEEP_SCREEN_ON MIUI powers the rear panel down after ~5 s; it is set (rear) or
        // cleared (main display) in applyDisplayPolicy. Never use FLAG_TURN_SCREEN_ON /
        // setTurnScreenOn: it wakes the front display.
        setShowWhenLocked(true)
        w.attributes = w.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        w.setDecorFitsSystemWindows(false)
        w.decorView.setBackgroundColor(Color.BLACK)
        Log.i(TAG, "double-tap opt-out: " + MiuiFlags.disableSubscreenDoubleTap(w))
    }

    private fun hideSystemBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        private const val TAG = "SpritePal/Rear"
        const val EXTRA_CONFIG = "config"
        const val ACTION_CONFIG = "app.spritepal.action.REAR_CONFIG"
        const val ACTION_STOP = "app.spritepal.action.REAR_STOP"
        private const val DIM_BRIGHTNESS = 0.02f

        /** The config this process last showed; outlives a re-created activity. */
        @Volatile private var lastShown: PetConfig? = null
    }
}

/**
 * MIUI swallows a double tap on the rear panel (it sleeps the panel) unless the window carries
 * MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP. Technique from Magic Rear (MIT). Hidden API, so all
 * reflection; a silent no-op anywhere the field does not exist (every non-Xiaomi device).
 *
 * UNVERIFIED: the field/method names below are the ones described for Magic Rear; they have not
 * been confirmed against HyperOS framework classes.
 */
internal object MiuiFlags {
    private const val FLAG_NAME = "MIUI_FLAG_DISABLE_SUBSCREEN_DOUBLE_TAP"

    fun disableSubscreenDoubleTap(window: Window): String = try {
        runCatching { HiddenApiBypass.addHiddenApiExemptions("Landroid/view/") }
        val flag = findFlag() ?: return "flag constant not present (not MIUI/HyperOS)"
        val lp = window.attributes
        val field = runCatching {
            WindowManager.LayoutParams::class.java.getDeclaredField("miuiFlags").apply { isAccessible = true }
        }.getOrNull()
        if (field != null) {
            field.setInt(lp, field.getInt(lp) or flag)
            window.attributes = lp
            "set via LayoutParams.miuiFlags (0x${flag.toString(16)})"
        } else {
            val m = Window::class.java.getMethod("setExtraFlags", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
            m.invoke(window, flag, flag)
            "set via Window.setExtraFlags (0x${flag.toString(16)})"
        }
    } catch (e: Throwable) {
        "failed: ${e.javaClass.simpleName}: ${e.message}"
    }

    private fun findFlag(): Int? {
        val owners = listOf("android.view.WindowManager\$LayoutParams", "android.view.MiuiWindowManager\$LayoutParams")
        for (name in owners) {
            val v = runCatching {
                Class.forName(name).getDeclaredField(FLAG_NAME).apply { isAccessible = true }.getInt(null)
            }.getOrNull()
            if (v != null) return v
        }
        return null
    }
}
