package app.spritepal.rear

import android.app.Activity
import android.app.KeyguardManager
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
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.spritepal.rear.host.Dimmer
import app.spritepal.rear.host.PageDeck
import app.spritepal.rear.host.RearLaunchConfig
import app.spritepal.rear.host.RearWindow
import app.spritepal.rear.host.SheetLayer
import app.spritepal.rear.host.ShellGestureLayout
import app.spritepal.rear.service.PanelService
import app.spritepal.rear.service.PanelState

/**
 * The rear display host: shows the registered [RearPage]s as a deck (the one [PanelConfig.pageId]
 * names first, the others a swipe away), full screen, wrapped in the shell's gesture layer, with
 * the registered [RearSheet]s over them. Runs in its own ":rear" process (sharing a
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
    private lateinit var deck: PageDeck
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
        override fun onCovered(covered: Boolean) = deck.onCovered(covered)
    }

    /**
     * Back (the system's band along the right edge) never closes the panel: there is nothing
     * behind it to go back to. It leads to the home page. An open sheet takes Back first.
     */
    private val backCallback = OnBackInvokedCallback { deck.goHome(animated = true) }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_CONFIG -> intent.getStringExtra(EXTRA_CONFIG)?.let { applyConfig(parse(it), "broadcast") }
                ACTION_SIGNALS -> applySignals(RearSignals.fromJson(intent.getStringExtra(EXTRA_SIGNALS)))
                ACTION_STOP -> finishAndRemoveTask()
                // Unlocked while still on the main display (where a lock-time start lands
                // first): out of the owner's way now, not at the watchdog's next look.
                Intent.ACTION_USER_PRESENT -> checkPlacement()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RearWindow.setUp(this)
        RearWindow.applyDisplayPolicy(window, display)
        dimmer = Dimmer(window) { dim ->
            deck.onDimmed(dim)
            sheets.dimmed = dim
        }
        shell = ShellGestureLayout(
            this,
            claims = { x, y -> deck.current?.let { p -> runCatching { p.claimsTouch(x, y) }.getOrDefault(false) } == true },
            claimsExclusively = { x, y -> deck.current?.let { p -> runCatching { p.claimsTouchExclusively(x, y) }.getOrDefault(false) } == true },
            onGesture = ::onShellGesture,
        )
        deck = PageDeck(shell, host, RearKit.registry)
        lastSignals?.let { deck.onSignals(it) }
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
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
            addAction(Intent.ACTION_USER_PRESENT)
        }, RECEIVER_NOT_EXPORTED)
        readGeometry()
        // An intent without our extra (a re-creation, or a start by anything but our shell
        // service) used to show the bare defaults until the real settings arrived.
        val (initial, source) = RearLaunchConfig.choose(
            intent?.getStringExtra(EXTRA_CONFIG), PanelState.knownLaunchToken(this), lastShown, RearKit.registry.defaultPageId,
        ) { PanelState.savedConfig(this) }
        applyConfig(initial, source.name.lowercase())
        // What this process last received shows at once; the main process sends the current
        // snapshot as soon as it can (nothing, if the panel is off).
        runCatching { PanelService.requestSignals(this) }.onFailure { Log.w(TAG, "could not ask for signals: $it") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val json = intent.getStringExtra(EXTRA_CONFIG) ?: return
        // This activity is exported: settings are only taken from a launch of our own.
        if (!RearLaunchConfig.trusted(json, PanelState.knownLaunchToken(this))) {
            Log.w(TAG, "a start with settings that are not ours: ignored")
            return
        }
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
        // Back as a key (older dispatch, adb): closes an open sheet first, else leads home.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !sheets.onBack()) deck.goHome(animated = true)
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
        runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback) }
        sheets.destroy()
        deck.destroy()
        super.onDestroy()
    }

    private fun parse(json: String) = RearConfig.fromJson(json, RearKit.registry.defaultPageId)

    private fun applyConfig(c: RearConfig, source: String) {
        lastShown = c
        if (configApplied && c == config) return // the same settings delivered twice: nothing to do
        Log.i(TAG, "config ($source) ${c.toJson()}")
        configApplied = true
        config = c
        deck.onConfig(c)
        onActivity()
    }

    private fun applySignals(s: RearSignals) {
        lastSignals = s
        deck.onSignals(s)
        sheets.onSignals(s)
    }

    private fun readGeometry() {
        val d = display ?: return
        // Hoisted to the front: the rear's reserved strips do not apply there.
        geometry = if (d.displayId == Display.DEFAULT_DISPLAY) null else RearGeometry.read(d)
        Log.i(TAG, "display ${d.displayId} geometry $geometry")
        shell.setGeometry(geometry)
        deck.onGeometry(geometry)
        sheets.onGeometry(geometry)
    }

    private fun onActivity() = dimmer.onActivity(config.panel.dimAfterMinutes)

    /** A swipe moves along the deck; at its end it runs the action bound to it. True for an action. */
    private fun onShellGesture(gesture: ShellGesture): Boolean {
        if (deck.step(gesture)) return false
        val registry = RearKit.registry
        val available = { id: String -> registry.action(id)?.let { a -> runCatching { a.isAvailable(this) }.getOrDefault(false) } == true }
        val actionId = config.panel.actionFor(gesture, available)
        return when {
            actionId == null -> false.also { Log.i(TAG, "gesture $gesture -> nothing") }
            // Actions that act on something named (dismiss this notification) are for pages
            // and sheets to ask for, never for a bare swipe.
            registry.action(actionId)?.offeredForGestures == false ->
                false.also { Log.i(TAG, "gesture $gesture -> $actionId, not a gesture's action: nothing done") }
            // Bound earlier to an action this build or this phone does not have: nothing happens.
            !available(actionId) -> false.also { Log.i(TAG, "gesture $gesture -> $actionId, not available here: nothing done") }
            else -> {
                Log.i(TAG, "gesture $gesture -> $actionId")
                // At once, in this process: the action takes a moment to show (a camera opening).
                deck.current?.let { p -> runCatching { p.onGestureAction(gesture, actionId) }.onFailure { Log.w(TAG, "page feedback failed", it) } }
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
        // On the main display with the phone unlocked means in front of the owner's eyes, over
        // whatever they were doing: step back at once. The watchdog moves the task to the rear,
        // where it comes up again. Locked, it stays: that is the route onto the rear then.
        if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false) {
            Log.i(TAG, "on the main display while the phone is in use: stepping back")
            runCatching { moveTaskToBack(true) }
        }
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
