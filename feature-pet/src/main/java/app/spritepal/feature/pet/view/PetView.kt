package app.spritepal.feature.pet.view

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.hud.AndroidHudArt
import app.spritepal.feature.pet.hud.HudPresenter
import app.spritepal.feature.pet.sprites.LoadedSprites
import app.spritepal.feature.pet.sprites.SpriteLoader
import app.spritepal.pet.Activity
import app.spritepal.pet.Box
import app.spritepal.pet.Env
import app.spritepal.pet.GestureReader
import app.spritepal.pet.PetEvent
import app.spritepal.pet.PetFrame
import app.spritepal.pet.PetSim
import app.spritepal.pet.Pets
import app.spritepal.pet.SpritePose
import app.spritepal.rear.MediaActions
import app.spritepal.rear.RearSignals
import app.spritepal.stage.Biome
import app.spritepal.stage.Biomes
import app.spritepal.stage.Hud
import app.spritepal.stage.HudButton
import app.spritepal.stage.HudMetrics
import app.spritepal.stage.Stage
import app.spritepal.stage.StageStyle
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt
import java.util.concurrent.Executors

/**
 * The whole pet scene in one view: scenery, creature, particles, touch. Used full-screen on the
 * rear display and as the live preview on the front.
 *
 * A thin shell: the scene is composed by [Stage] into a small world-pixel buffer, copied into a
 * bitmap and enlarged with nearest-neighbour. The pet's behaviour lives in [PetSim]. This class
 * only wires Android inputs (touch, sensors, charger, clock) to those and paces frames. It must
 * never crash its host: every call into the pet/stage code is guarded, and failures degrade to
 * drawing the scenery alone.
 *
 * Battery: it is on screen all day, so the loop does as little as it can (see Pacing.kt). The
 * simulation steps at 30 fps while something moves and 10 fps while the creature only breathes
 * or sleeps; a step is drawn only when the stage says its pixels would change; between steps
 * the loop waits for the next due vsync instead of waking on all of them. Anything from outside
 * the simulation (touch, shake, charger, config, sprite, size, keep-out, signals) forces a
 * drawn frame and full rate at once.
 *
 * The HUD (clock, notification bubble and tray, now-playing strip, the notification list) is
 * decided by [HudPresenter] from the signals the host hands over ([setSignals]) and drawn by the
 * stage into the same world. It changes the picture only when what it shows changes (the minute,
 * a bubble coming or going, a marquee step, a button press, the list moving), so it does not
 * defeat frame skipping: an open list nobody touches draws nothing.
 *
 * While the list is open every touch is its own (the creature gets none; a touch outside the
 * panel only closes it), and [claimsTouch] says so, so no shell swipe starts there either.
 */
class PetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    // Set at the end of construction; View's constructor can call overridden hooks before that.
    private var initialized = false

    private var config = PetConfig()
    private var keepOutLeftPx = 0
    private var keepOutRightPx = 0
    private var reservedBottomPx = 0
    private var cornerPx = 0

    // ---- HUD
    private val hudPresenter = HudPresenter(AndroidHudArt())
    private var hud: Hud = Hud.NONE
    /** The pointer pressing a strip button; the rest of that touch is the button's. */
    private var buttonPointer = INVALID_POINTER
    private var lastFootX = Float.NaN

    /** The pointer the notification list (or the tray) owns; the rest of that touch is the list's. */
    private var listPointer = INVALID_POINTER

    /** Called with a [MediaActions] id when a strip button is tapped. */
    var onMediaAction: ((String) -> Unit)? = null

    /** Called with a notification's key when it is swiped away in the list. */
    var onDismissNotification: ((String) -> Unit)? = null

    // ---- world
    private var geometry: WorldGeometry? = null
    private var stage: Stage? = null
    private var bitmap: Bitmap? = null
    private var restFrame: PetFrame? = null
    private val dst = Rect()
    private val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
        isDither = false
    }

    // ---- creature
    private var sprites: LoadedSprites? = null
    private var requestedKey: String? = null
    private var loadGeneration = 0
    private var sim: PetSim? = null
    private var gestures: GestureReader? = null
    private var areaDirty = true
    private var asleep = false
    /** The biome "auto" picks for the loaded creature; worked out once per sprite load. */
    private var autoBiome: Biome? = null
    /** Style last handed to the stage. */
    private var style: StageStyle? = null
    /** Drawing the creature threw (e.g. the warp is unavailable): keep to scenery only. */
    private var creatureBroken = false
    private val loggedFailures = HashSet<String>()

    // ---- inputs
    private val tilt = TiltFilter()
    private val shake = ShakeDetector()
    private var activePointer = INVALID_POINTER
    private val sensorManager: SensorManager? = context.getSystemService(SensorManager::class.java)
    private var sensorsOn = false
    private var dimmed = false
    private var chargerOn = false
    private var displayListenerOn = false
    private var env = Env()
    /** Set by [stepSim] when the simulation asked for particles this step. */
    private var fxSpawned = false
    private var hour = 12
    private var minute = 0
    private var date: LocalDate = LocalDate.of(2026, 1, 1)
    private var clockReadAtMs = Long.MIN_VALUE

    // ---- frame loop
    private var running = false
    /** Choreographer frame time of the last simulation step; 0 = none since (re)starting. */
    private var lastStepNanos = 0L
    private val governor = PaceGovernor()
    private val skipper = FrameSkipper()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val choreographer: Choreographer by lazy { Choreographer.getInstance() }
    private val frameCallback = Choreographer.FrameCallback { onVsync(it) }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_GRAVITY -> tilt.onGravity(v[0], v[1], v[2], event.timestamp)
                Sensor.TYPE_ACCELEROMETER -> {
                    if (gravitySensor == null) tilt.onGravity(v[0], v[1], v[2], event.timestamp)
                    if (shake.onSample(event.timestamp / 1_000_000L, v[0], v[1], v[2])) {
                        dispatch(SHAKE)
                        hurry()
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }
    private val gravitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val accelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val chargerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_POWER_CONNECTED) {
                dispatch(PLUG_IN)
                hurry()
            }
        }
    }

    /** Pauses the loop while this view's display is off (it can stay "visible" then). */
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == display?.displayId) updateRunning()
        }
    }

    init {
        sim = guarded("create simulation") { Pets.newSim(System.nanoTime()) }
        gestures = guarded("create gesture reader") { Pets.newGestureReader() }
        // Tell the system this content never needs more than 30 fps, so a variable-refresh
        // panel (the rear one is 120 Hz capable) may run slower while showing it.
        if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = FramePacer.ACTIVE_FPS.toFloat()
        initialized = true
    }

    // ============================================================================ public API

    /** Switch creature or settings. Safe to call before the view is attached or laid out. */
    fun setConfig(config: PetConfig) {
        if (config == this.config) return
        val old = this.config
        this.config = config
        if (config.worldScale != old.worldScale) rebuildWorld()
        applyStyle()
        requestLoad()
        redraw()
    }

    /**
     * The host dimmed the screen (or undimmed it). While dimmed and asleep the motion sensors
     * are switched off; see [SensorPolicy].
     */
    fun setDimmed(dimmed: Boolean) {
        if (dimmed == this.dimmed) return
        this.dimmed = dimmed
        if (dimmed && hudPresenter.list.isOpen) {
            guarded("list close") { hudPresenter.list.close(SystemClock.uptimeMillis()) }
            redraw()
        }
        updateSensors()
    }

    /**
     * Strips of the view, in view pixels, the pet must keep out of (lens column on the left,
     * system Back band on the right). Scenery still draws there.
     */
    fun setKeepOut(leftPx: Int, rightPx: Int) {
        if (leftPx == keepOutLeftPx && rightPx == keepOutRightPx) return
        keepOutLeftPx = leftPx
        keepOutRightPx = rightPx
        areaDirty = true
        applyHudMetrics()
        redraw()
    }

    /**
     * The strip along the bottom where the system takes touches (no touch target goes there)
     * and the corner radius, in view pixels. The HUD lays itself out around them.
     */
    fun setReserved(bottomPx: Int, cornerPx: Int) {
        if (bottomPx == reservedBottomPx && cornerPx == this.cornerPx) return
        reservedBottomPx = bottomPx
        this.cornerPx = cornerPx
        applyHudMetrics()
        redraw()
    }

    /**
     * What the HUD may show: clock format, notifications, what is playing ([RearSignals]). A
     * notification that just alerted makes the creature perk up (calmly; see PetEvent.Alert).
     */
    fun setSignals(signals: RearSignals) {
        val now = SystemClock.uptimeMillis()
        val g = geometry
        val foot = lastFootX.takeIf { !it.isNaN() } ?: (g?.visibleWidth?.div(2f) ?: 0f)
        // The bubble goes to the side with more room.
        val mid = g?.let { (it.toWorldX(keepOutLeftPx.toFloat()) + it.visibleWidth - it.toWorldX(keepOutRightPx.toFloat())) / 2f } ?: foot
        val side = if (foot < mid) 1 else -1
        val alert = guarded("hud signals") { hudPresenter.setSignals(signals, now, side) } == true
        if (alert) dispatch(listOf(PetEvent.Alert(foot + side * ALERT_REACH)))
        redraw()
    }

    /**
     * True when a touch starting at ([viewX], [viewY]) is this view's own: anywhere while the
     * notification list is open, on the tray, on the creature, or on a strip button.
     */
    fun claimsTouch(viewX: Float, viewY: Float): Boolean =
        listClaims(viewX, viewY) || hitsCreature(viewX, viewY) || buttonAt(viewX, viewY) != null

    /** The notification list is open: every touch is its own, flicks included. */
    val listOpen: Boolean get() = hudPresenter.list.isOpen

    private fun listClaims(viewX: Float, viewY: Float): Boolean {
        val g = geometry ?: return false
        val st = stage ?: return false
        return guarded("list claims") {
            hudPresenter.list.claims(g.toWorldX(viewX), g.toWorldY(viewY), st.hudTrayRect, hitsCreature(viewX, viewY))
        } == true
    }

    /**
     * True when this view is on the rear screen. The motion sensors report relative to the
     * front of the phone, so tilt is mirrored there and "face down" means lying on the front.
     * False (the default) for the front-screen preview, where face-down detection is off.
     */
    fun setRearFacing(rear: Boolean) {
        if (tilt.rearFacing == rear) return
        tilt.rearFacing = rear
        tilt.reset()
    }

    /**
     * Acknowledge a swipe across the screen that set something off: the creature looks toward
     * the side the finger went ([towardLeft]) with a small hop. Wakes a sleeping one.
     */
    fun notice(towardLeft: Boolean) {
        val g = geometry ?: return
        dispatch(listOf(PetEvent.Notice(g.toWorldX(if (towardLeft) 0f else width.toFloat()))))
        hurry()
    }

    // ============================================================================ lifecycle

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!chargerOn) {
            context.registerReceiver(
                chargerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED), Context.RECEIVER_NOT_EXPORTED,
            )
            chargerOn = true
        }
        if (!displayListenerOn) {
            context.getSystemService(DisplayManager::class.java)?.registerDisplayListener(displayListener, mainHandler)
            displayListenerOn = true
        }
        requestLoad()
        updateRunning()
    }

    override fun onDetachedFromWindow() {
        updateRunning(forceStop = true)
        if (chargerOn) {
            runCatching { context.unregisterReceiver(chargerReceiver) }
            chargerOn = false
        }
        if (displayListenerOn) {
            runCatching { context.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(displayListener) }
            displayListenerOn = false
        }
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (initialized) updateRunning()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (initialized) updateRunning()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildWorld()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
        super.onConfigurationChanged(newConfig)
        // Moving to another display arrives here; that display may be in another power state.
        if (initialized) updateRunning()
    }

    private fun updateRunning(forceStop: Boolean = false) {
        val should = !forceStop && isAttachedToWindow && windowVisibility == VISIBLE && isShown &&
            displayShowsContent(display?.state)
        if (should != running) {
            running = should
            if (should) {
                lastStepNanos = 0L
                governor.kick()
                skipper.force()
                scheduleNext()
            } else {
                choreographer.removeFrameCallback(frameCallback)
                shake.reset()
                // Nobody sees an open list on a dark display; it is not there when it lights up.
                guarded("list close") { hudPresenter.list.closeNow() }
                listPointer = INVALID_POINTER
                // A finger that was down is gone as far as we are concerned.
                if (activePointer != INVALID_POINTER) {
                    activePointer = INVALID_POINTER
                    gestures?.let { g -> dispatch(guarded("gesture cancel") { g.onCancel() }) }
                }
            }
        }
        updateSensors()
    }

    private fun updateSensors() = setSensors(SensorPolicy.wanted(running, asleep, dimmed))

    private fun setSensors(on: Boolean) {
        val sm = sensorManager ?: return
        if (on == sensorsOn) return
        sensorsOn = on
        if (on) {
            shake.reset()
            gravitySensor?.let { sm.registerListener(sensorListener, it, SensorPolicy.GRAVITY_PERIOD_US) }
            accelSensor?.let {
                sm.registerListener(sensorListener, it, SensorPolicy.ACCEL_PERIOD_US, SensorPolicy.ACCEL_MAX_LATENCY_US)
            }
        } else {
            sm.unregisterListener(sensorListener)
        }
    }

    // ============================================================================ world + sprites

    private fun rebuildWorld() {
        if (width <= 0 || height <= 0) return
        val g = WorldGeometry(width, height, config.worldScale)
        if (g == geometry && stage != null) return
        geometry = g
        val st = Stage(g.worldWidth, g.worldHeight)
        stage = st
        style = null
        applyStyle()
        bitmap = Bitmap.createBitmap(g.worldWidth, g.worldHeight, Bitmap.Config.ARGB_8888)
        dst.set(0, 0, g.worldWidth * g.scale, g.worldHeight * g.scale)
        restFrame = PetFrame(g.visibleWidth / 2f, st.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        areaDirty = true
        applyHudMetrics()
        skipper.force()
        step(0f) // draw at once: the old bitmap no longer fits
    }

    /** Tells the stage (and the presenter) where the HUD may go on this screen. */
    private fun applyHudMetrics() {
        val st = stage ?: return
        val g = geometry ?: return
        val minTouch = (MIN_TOUCH_DP * resources.displayMetrics.density).roundToInt()
        guarded("hud metrics") {
            st.setHudMetrics(HudMetrics.fromScreen(g.scale, keepOutLeftPx, keepOutRightPx, reservedBottomPx, cornerPx, minTouch))
            hudPresenter.setLayout(st.hudLayout)
        }
        skipper.force()
    }

    /** Hands the stage the look for the current setting and creature, if that changed. */
    private fun applyStyle() {
        val st = stage ?: return
        val s = stageStyleFor(config.background, autoBiome)
        if (s == style) return
        style = s
        guarded("set style") { st.setStyle(s) }
        skipper.force()
    }

    private fun spriteKey(c: PetConfig) = "${c.spriteId}|${c.shiny}|${c.female}"

    /** Starts loading the configured sprites unless that load is already done or in flight. */
    private fun requestLoad() {
        val key = spriteKey(config)
        if (key == requestedKey) return
        requestedKey = key
        val generation = ++loadGeneration
        val cfg = config
        val appContext = context.applicationContext
        LOADER.execute {
            val result = try {
                SpriteLoader.load(appContext, cfg)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is OutOfMemoryError) throw t
                Log.w(TAG, "Could not load sprite ${cfg.spriteId}", t)
                null
            }
            // Once per sprite, here off the main thread; used while the setting is "auto".
            val biome = result?.let {
                try {
                    Biomes.forSprite(it.front.argb, it.front.info)
                } catch (t: Throwable) {
                    if (t is VirtualMachineError) throw t
                    Log.w(TAG, "Could not pick a biome for ${cfg.spriteId}", t)
                    null
                }
            }
            mainHandler.post {
                if (generation == loadGeneration && result != null) onSpritesLoaded(result, biome)
            }
        }
    }

    private fun onSpritesLoaded(loaded: LoadedSprites, biome: Biome?) {
        sprites = loaded
        autoBiome = biome
        creatureBroken = false
        areaDirty = true
        // The stage compares frames, not images: tell it the picture behind them changed.
        stage?.invalidate()
        applyStyle()
        redraw()
    }

    private fun resetSimIfNeeded(s: PetSim, spr: LoadedSprites, st: Stage) {
        if (!areaDirty) return
        val g = geometry ?: return
        areaDirty = false
        s.reset(g.playArea(keepOutLeftPx, keepOutRightPx, st.floorY), spr.front.info, spr.back?.info)
    }

    // ============================================================================ frame loop

    private fun onVsync(frameTimeNanos: Long) {
        if (!running) return
        val interval = governor.intervalNanos
        val since = if (lastStepNanos == 0L) interval else frameTimeNanos - lastStepNanos
        if (FramePacer.isDue(since, interval)) {
            lastStepNanos = frameTimeNanos
            step(FramePacer.dtSec(since))
        }
        scheduleNext()
    }

    /** Asks for the vsync on which the next step is due (not every vsync up to it). */
    private fun scheduleNext() {
        if (!running) return
        choreographer.removeFrameCallback(frameCallback)
        val delay = FramePacer.delayMillis(lastStepNanos, governor.intervalNanos, System.nanoTime())
        if (delay <= 0L) choreographer.postFrameCallback(frameCallback)
        else choreographer.postFrameCallbackDelayed(frameCallback, delay)
    }

    /** Something outside the simulation happened: full rate, and draw the next step. */
    private fun hurry() {
        governor.kick()
        skipper.force()
        if (running) {
            // The pending callback may be up to a resting interval away; step on the next vsync
            // that is due at the full rate instead.
            choreographer.removeFrameCallback(frameCallback)
            choreographer.postFrameCallback(frameCallback)
        }
    }

    /** Make the next frame a drawn one; draw it now if the loop is not running. */
    private fun redraw() {
        if (running) hurry() else {
            skipper.force()
            step(0f)
        }
    }

    /** One simulation step of [dt] seconds, drawn if anything visible changed. */
    private fun step(dt: Float) {
        val st = stage ?: return
        val bmp = bitmap ?: return
        updateClock()
        val now = SystemClock.uptimeMillis()
        hud = guarded("hud") { hudPresenter.hud(now, hour, minute, date, System.currentTimeMillis()) } ?: Hud.NONE
        // The list opening, a row sliding out: full rate until it is done.
        if (guarded("list animating") { hudPresenter.list.animating(now) } == true) governor.kick()
        val fingerDown = activePointer != INVALID_POINTER || buttonPointer != INVALID_POINTER || listPointer != INVALID_POINTER
        val spr = sprites
        if (spr == null || creatureBroken) {
            // Degraded (sprite loading or undrawable): always draw, at the resting rate.
            governor.onStep(dt, null, fxSpawned = false, fingerDown = fingerDown)
            guarded("render scenery") { st.renderScenery(skipper.renderDt(dt), hour, minute, hud) }
            publish(bmp, st)
            return
        }
        val frame = stepSim(dt, spr, st)
        lastFootX = frame.footX
        setAsleep(frame.activity == Activity.SLEEPING)
        governor.onStep(dt, frame, fxSpawned, fingerDown)
        val renderDt = skipper.renderDt(dt)
        // A failing check (null) counts as "changed".
        if (!skipper.forced && guarded("change check") { st.wouldChange(renderDt, frame, hour, minute, hud) } == false) {
            skipper.onSkipped(dt)
            return
        }
        if (skipper.mayDefer(dt, asleep, resting = !governor.active, dimmed = dimmed)) {
            skipper.onSkipped(dt)
            return
        }
        val ok = guarded("render creature") { st.render(renderDt, frame, spr.front, spr.back, hour, minute, hud); true }
        if (ok == null) {
            creatureBroken = true
            guarded("render scenery") { st.renderScenery(0f, hour, minute, hud) }
        }
        publish(bmp, st)
    }

    private fun publish(bmp: Bitmap, st: Stage) {
        bmp.setPixels(st.pixels, 0, st.width, 0, 0, st.width, st.height)
        skipper.onRendered()
        invalidate()
    }

    private fun setAsleep(value: Boolean) {
        if (value == asleep) return
        asleep = value
        updateSensors()
    }

    /** Advances the simulation one step, or returns a still pose when there is none. */
    private fun stepSim(dt: Float, spr: LoadedSprites, st: Stage): PetFrame {
        fxSpawned = false
        val s = sim
        val rest = restFrame ?: PetFrame(st.width / 2f, st.floorY.toFloat(), SpritePose(), false, Activity.IDLE)
        if (s == null) return rest
        val frame = guarded("simulation step") {
            resetSimIfNeeded(s, spr, st)
            gestures?.let { g ->
                val ev = g.onFrame(SystemClock.uptimeMillis())
                if (ev.isNotEmpty()) {
                    for (i in ev.indices) s.handle(ev[i])
                    governor.kick()
                    skipper.force()
                }
            }
            val f = s.step(dt, currentEnv())
            val fx = s.drainFx()
            if (fx.isNotEmpty()) {
                st.spawn(fx)
                fxSpawned = true
            }
            f
        }
        if (frame == null) {
            // A broken simulation would throw every frame; stand the creature still instead.
            sim = null
            gestures = null
            return rest
        }
        return frame
    }

    /** The simulation's surroundings; a new object only when a value changed. */
    private fun currentEnv(): Env {
        val e = env
        val music = hudPresenter.musicPlaying
        if (e.tiltX != tilt.tiltX || e.hour != hour || e.faceDown != tilt.faceDown || e.music != music) {
            env = Env(tiltX = tilt.tiltX, hour = hour, faceDown = tilt.faceDown, music = music)
        }
        return env
    }

    private fun updateClock() {
        val now = SystemClock.uptimeMillis()
        if (!clockDue(now, clockReadAtMs, CLOCK_EVERY_MS)) return
        clockReadAtMs = now
        val t = LocalDateTime.now()
        hour = t.hour
        minute = t.minute
        date = t.toLocalDate()
    }

    override fun onDraw(canvas: Canvas) {
        val bmp = bitmap
        if (bmp == null) canvas.drawColor(Color.BLACK) else canvas.drawBitmap(bmp, null, dst, paint)
    }

    // ============================================================================ touch

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (handleListTouch(event)) return true
        if (handleButtonTouch(event)) return true
        val g = geometry
        // Every touch is drawn and run at full rate (MOVE included: a finger is down anyway).
        if (event.actionMasked == MotionEvent.ACTION_MOVE) {
            governor.kick()
            skipper.force()
        } else {
            hurry()
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointer = event.getPointerId(0)
                if (g != null) {
                    val x = g.toWorldX(event.x)
                    val y = g.toWorldY(event.y)
                    gesture("gesture down") { it.onDown(event.eventTime, x, y, petBox()) }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(activePointer)
                if (i >= 0 && g != null) {
                    val x = g.toWorldX(event.getX(i))
                    val y = g.toWorldY(event.getY(i))
                    gesture("gesture move") { it.onMove(event.eventTime, x, y, petBox()) }
                }
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val i = event.actionIndex
                if (activePointer != INVALID_POINTER && event.getPointerId(i) == activePointer) {
                    activePointer = INVALID_POINTER
                    if (g != null) {
                        val x = g.toWorldX(event.getX(i))
                        val y = g.toWorldY(event.getY(i))
                        gesture("gesture up") { it.onUp(event.eventTime, x, y) }
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                activePointer = INVALID_POINTER
                gesture("gesture cancel") { it.onCancel() }
            }
        }
        return true
    }

    /**
     * True when a touch at ([viewX], [viewY]) in this view's pixels lands on the creature (its
     * hit box, which is a little more generous than the sprite). False while there is none.
     */
    fun hitsCreature(viewX: Float, viewY: Float): Boolean {
        val g = geometry ?: return false
        return petBox().contains(g.toWorldX(viewX), g.toWorldY(viewY))
    }

    /**
     * The strip button a touch at view ([viewX], [viewY]) presses, or null. Above the system's
     * bottom strip the creature wins where it stands; below, the buttons do.
     */
    private fun buttonAt(viewX: Float, viewY: Float): HudButton? {
        val g = geometry ?: return null
        val st = stage ?: return null
        if (!hudPresenter.stripVisible(SystemClock.uptimeMillis())) return null
        val wx = g.toWorldX(viewX)
        val wy = g.toWorldY(viewY)
        val b = st.hudLayout.buttonAt(wx, wy) ?: return null
        if (viewY < height - reservedBottomPx && petBox().contains(wx, wy)) return null
        return b
    }

    /**
     * Touches for the notification list: all of them while it is open, and a tap on the tray
     * while it is closed. True when [event] was one (nobody else gets it then).
     */
    private fun handleListTouch(event: MotionEvent): Boolean {
        val g = geometry ?: return false
        val st = stage ?: return false
        val list = hudPresenter.list
        val now = event.eventTime
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = g.toWorldX(event.x)
                val y = g.toWorldY(event.y)
                val mine = guarded("list down") { list.down(x, y, now, st.hudTrayRect, hitsCreature(event.x, event.y)) } == true
                if (!mine) return false
                listPointer = event.getPointerId(0)
                hurry()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (listPointer == INVALID_POINTER) return false
                val i = event.findPointerIndex(listPointer)
                if (i >= 0) guarded("list move") { list.move(g.toWorldX(event.getX(i)), g.toWorldY(event.getY(i)), now) }
                governor.kick()
                skipper.force()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (listPointer == INVALID_POINTER) return false
                if (event.getPointerId(event.actionIndex) != listPointer) return true
                listPointer = INVALID_POINTER
                val i = event.actionIndex
                val key = guarded("list up") { list.up(g.toWorldX(event.getX(i)), g.toWorldY(event.getY(i)), now) }
                if (key != null) onDismissNotification?.invoke(key)
                hurry()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (listPointer == INVALID_POINTER) return false
                listPointer = INVALID_POINTER
                guarded("list cancel") { list.cancel(now) }
                hurry()
                return true
            }
            // A second finger while the list has the first: the list's too.
            else -> return listPointer != INVALID_POINTER
        }
    }

    /** Touches that start on a strip button stay the button's. True when [event] was one. */
    private fun handleButtonTouch(event: MotionEvent): Boolean {
        val now = SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val b = buttonAt(event.x, event.y) ?: return false
                buttonPointer = event.getPointerId(0)
                hudPresenter.press(b, now)
                hurry()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (buttonPointer == INVALID_POINTER) return false
                val i = event.findPointerIndex(buttonPointer)
                val g = geometry
                val st = stage
                if (i >= 0 && g != null && st != null) {
                    val b = st.hudLayout.buttonAt(g.toWorldX(event.getX(i)), g.toWorldY(event.getY(i)))
                    if (b == null) {
                        hudPresenter.cancelPress()
                        hurry()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                if (buttonPointer == INVALID_POINTER) return false
                if (event.getPointerId(event.actionIndex) != buttonPointer) return true
                buttonPointer = INVALID_POINTER
                val fired = hudPresenter.release(now)
                hurry()
                val id = when (fired) {
                    HudButton.PREVIOUS -> MediaActions.PREVIOUS
                    HudButton.PLAY_PAUSE -> MediaActions.PLAY_PAUSE
                    HudButton.NEXT -> MediaActions.NEXT
                    null -> null
                }
                if (id != null) onMediaAction?.invoke(id)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (buttonPointer == INVALID_POINTER) return false
                buttonPointer = INVALID_POINTER
                hudPresenter.cancelPress()
                hurry()
                return true
            }
            else -> return buttonPointer != INVALID_POINTER
        }
    }

    private fun petBox(): Box = sim?.let { s -> guarded("hit box") { s.hitBox() } } ?: NO_BOX

    private inline fun gesture(what: String, block: (GestureReader) -> List<PetEvent>) {
        val g = gestures ?: return
        dispatch(guarded(what) { block(g) })
    }

    private fun dispatch(events: List<PetEvent>?) {
        if (events.isNullOrEmpty()) return
        val s = sim ?: return
        guarded("handle event") { for (e in events) s.handle(e) }
    }

    // ============================================================================ safety

    /**
     * Runs [block], logging (once per [what]) and returning null on any failure, including
     * NotImplementedError from parts of the pet module that have not landed yet.
     */
    private inline fun <T> guarded(what: String, block: () -> T): T? = try {
        block()
    } catch (t: Throwable) {
        if (t is VirtualMachineError) throw t
        if (loggedFailures.add(what)) Log.w(TAG, "PetView: $what failed; continuing without it", t)
        null
    }

    private companion object {
        const val TAG = "PetView"
        const val INVALID_POINTER = -1
        const val CLOCK_EVERY_MS = 1000L
        const val MIN_TOUCH_DP = 48f
        /** How far beside the creature a bubble counts as being, for it to turn toward, world px. */
        const val ALERT_REACH = 40f
        val NO_BOX = Box(0f, 0f, 0f, 0f)
        val SHAKE: List<PetEvent> = listOf(PetEvent.Shake)
        val PLUG_IN: List<PetEvent> = listOf(PetEvent.PlugIn)

        /** One background thread for decoding sprites, shared by all views. */
        val LOADER = Executors.newSingleThreadExecutor { r -> Thread(r, "PetView-sprites").apply { isDaemon = true } }
    }
}
