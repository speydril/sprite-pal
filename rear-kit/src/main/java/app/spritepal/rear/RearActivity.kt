package app.spritepal.rear

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import app.spritepal.rear.host.Dimmer
import app.spritepal.rear.host.RearLaunchConfig
import app.spritepal.rear.host.RearWindow
import app.spritepal.rear.host.SheetLayer
import app.spritepal.rear.host.ShellGestureLayout
import app.spritepal.rear.service.PanelService
import app.spritepal.rear.service.PanelState

/**
 * The rear display host: shows the registered [RearPage] that [PanelConfig.pageId] names, full
 * screen, wrapped in the shell's gesture layer, with the registered [RearSheet]s over it. Runs in its own ":rear" process (sharing a
 * process with the front UI made the panel go dark when the app was backgrounded, per Magic
 * Rear). The shell starts it by this class name, which therefore never changes.
 *
 * It never decides where it lives: if the system hoists it to the main display (keyguard), it
 * keeps drawing and asks the main process's watchdog to put it back.
 */
class RearActivity : Activity() {

    private lateinit var shell: ShellGestureLayout
    private lateinit var sheets: SheetLayer
    private lateinit var dimmer: Dimmer
    private var started = false
    private var covered = false
    private var page: RearPageInstance? = null
    private var pageId: String? = null
    private var geometry: RearGeometry? = null
    private var config = RearConfig()
    private var configApplied = false

    private val host = object : RearHost {
        override val context: Context get() = this@RearActivity
        override fun onUserActivity() = onActivity()
        override fun requestAction(actionId: String, argument: String?) = this@RearActivity.requestAction(actionId, argument)
    }

    /** Sheets close and nothing peeks while this display is off. */
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == display?.displayId) updateShowing()
        }
    }

    private val sheetListener = object : SheetLayer.Listener {
        override fun onCovered(covered: Boolean) {
            this@RearActivity.covered = covered
            page?.let { p -> runCatching { p.onCovered(covered) }.onFailure { Log.w(TAG, "page could not take covered", it) } }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_CONFIG -> intent.getStringExtra(EXTRA_CONFIG)?.let { applyConfig(parse(it), "broadcast") }
                ACTION_SIGNALS -> applySignals(RearSignals.fromJson(intent.getStringExtra(EXTRA_SIGNALS)))
                ACTION_STOP -> finishAndRemoveTask()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RearWindow.setUp(this)
        RearWindow.applyDisplayPolicy(window, display)
        dimmer = Dimmer(window) { dim ->
            page?.onDimmed(dim)
            sheets.dimmed = dim
        }
        shell = ShellGestureLayout(
            this,
            claims = { x, y -> page?.claimsTouch(x, y) == true },
            claimsExclusively = { x, y -> page?.claimsTouchExclusively(x, y) == true },
            onGesture = ::onShellGesture,
        )
        sheets = SheetLayer(shell, host, sheetListener)
        shell.sheets = sheets
        setContentView(shell)
        sheets.install(RearKit.registry.sheets)
        lastSignals?.let { sheets.onSignals(it) }
        getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        registerReceiver(receiver, IntentFilter().apply {
            addAction(ACTION_CONFIG)
            addAction(ACTION_STOP)
            addAction(ACTION_SIGNALS)
        }, RECEIVER_NOT_EXPORTED)
        readGeometry()
        // An intent without the extra (a re-creation, or a start by anything but our shell
        // service) used to show the bare defaults until the real settings arrived.
        val (initial, source) = RearLaunchConfig.choose(
            intent?.getStringExtra(EXTRA_CONFIG), lastShown, RearKit.registry.defaultPageId,
        ) { PanelState.savedConfig(this) }
        applyConfig(initial, source.name.lowercase())
        // What this process last received shows at once; the main process sends the current
        // snapshot as soon as it can (nothing, if the panel is off).
        runCatching { PanelService.requestSignals(this) }.onFailure { Log.w(TAG, "could not ask for signals: $it") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val json = intent.getStringExtra(EXTRA_CONFIG) ?: return
        // Only adopt intents that carry a config, so a later re-creation still finds one.
        setIntent(intent)
        applyConfig(parse(json), "new intent")
    }

    override fun onStart() {
        super.onStart()
        started = true
        updateShowing()
        RearWindow.hideSystemBars(window)
        RearWindow.applyDisplayPolicy(window, display)
        checkPlacement()
    }

    override fun onStop() {
        started = false
        updateShowing()
        super.onStop()
    }

    /** Sheets and peeks only while started on a lit display. */
    private fun updateShowing() {
        val state = display?.state
        sheets.showing = started && state != Display.STATE_OFF
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Back as a key (older dispatch, adb): closes an open sheet first.
        if (event.keyCode == KeyEvent.KEYCODE_BACK && sheets.active != null) {
            if (event.action == KeyEvent.ACTION_UP) sheets.onBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Moving between displays arrives here (size/density are in configChanges).
        RearWindow.applyDisplayPolicy(window, display)
        readGeometry()
        checkPlacement()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Any touch counts as activity, whatever the page or the shell gestures make of it.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) onActivity()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        dimmer.release()
        runCatching { unregisterReceiver(receiver) }
        runCatching { getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener) }
        sheets.destroy()
        page?.onDestroy()
        page = null
        super.onDestroy()
    }

    private fun parse(json: String) = RearConfig.fromJson(json, RearKit.registry.defaultPageId)

    private fun applyConfig(c: RearConfig, source: String) {
        lastShown = c
        if (configApplied && c == config) return // the same settings delivered twice: nothing to do
        Log.i(TAG, "config ($source) ${c.toJson()}")
        configApplied = true
        config = c
        showPage(c)
        onActivity()
    }

    private fun applySignals(s: RearSignals) {
        lastSignals = s
        page?.let { p -> runCatching { p.onSignals(s) }.onFailure { Log.w(TAG, "page could not take signals", it) } }
        sheets.onSignals(s)
    }

    /** Creates the page [c] names if it is not the one showing, then hands it its settings. */
    private fun showPage(c: RearConfig) {
        val wanted = RearKit.registry.pageFor(c.panel.pageId)
        if (wanted == null) {
            Log.w(TAG, "no page registered: showing nothing")
            return
        }
        if (wanted.id != pageId) {
            page?.onDestroy()
            page = null
            pageId = wanted.id
            val created = runCatching { wanted.create(host) }
                .onFailure { Log.e(TAG, "page ${wanted.id} could not be created", it) }
                .getOrNull() ?: return
            page = created
            shell.show(created.view)
            created.onGeometry(geometry)
            if (dimmer.dimmed) created.onDimmed(true)
            if (covered) runCatching { created.onCovered(true) }
            lastSignals?.let { runCatching { created.onSignals(it) } }
        }
        page?.onConfig(c.pageConfig(wanted.id))
    }

    private fun readGeometry() {
        val d = display ?: return
        // Hoisted to the front: the rear's reserved strips do not apply there.
        geometry = if (d.displayId == Display.DEFAULT_DISPLAY) null else RearGeometry.read(d)
        Log.i(TAG, "display ${d.displayId} geometry $geometry")
        shell.setGeometry(geometry)
        page?.onGeometry(geometry)
        sheets.onGeometry(geometry)
    }

    private fun onActivity() = dimmer.onActivity(config.panel.dimAfterMinutes)

    private fun onShellGesture(gesture: ShellGesture): Boolean {
        val registry = RearKit.registry
        val available = { id: String -> registry.action(id)?.let { a -> runCatching { a.isAvailable(this) }.getOrDefault(false) } == true }
        val actionId = config.panel.actionFor(gesture, available)
        return when {
            actionId == null -> false.also { Log.i(TAG, "gesture $gesture -> nothing") }
            // Bound earlier to an action this build or this phone does not have: nothing happens.
            !available(actionId) -> false.also { Log.i(TAG, "gesture $gesture -> $actionId, not available here: nothing done") }
            else -> {
                Log.i(TAG, "gesture $gesture -> $actionId")
                // At once, in this process: the action takes a moment to show (a camera opening).
                page?.let { p -> runCatching { p.onGestureAction(gesture, actionId) }.onFailure { Log.w(TAG, "page feedback failed", it) } }
                requestAction(actionId)
                true
            }
        }
    }

    private fun requestAction(actionId: String, argument: String? = null) {
        runCatching { PanelService.requestAction(this, actionId, argument) }
            .onFailure { Log.w(TAG, "could not ask for action $actionId: $it") }
    }

    private fun checkPlacement() {
        if (display?.displayId != Display.DEFAULT_DISPLAY) return
        // Off the rear (keyguard hoist or a system move). Ask the watchdog to act now instead
        // of on its next tick. Harmless if the service is not running.
        runCatching { PanelService.requestCheck(this) }
            .onFailure { Log.w(TAG, "could not poke PanelService: $it") }
    }

    companion object {
        private const val TAG = "SpritePal/Rear"
        const val EXTRA_CONFIG = "config"
        const val ACTION_CONFIG = "app.spritepal.action.REAR_CONFIG"
        const val ACTION_STOP = "app.spritepal.action.REAR_STOP"
        /** From the main process: a new [RearSignals] snapshot in [EXTRA_SIGNALS]. */
        const val ACTION_SIGNALS = "app.spritepal.action.REAR_SIGNALS"
        const val EXTRA_SIGNALS = "signals"

        /** The settings this process last showed; outlive a re-created activity. */
        @Volatile private var lastShown: RearConfig? = null

        /** The signals this process last received; a re-created page starts from them. */
        @Volatile private var lastSignals: RearSignals? = null
    }
}
