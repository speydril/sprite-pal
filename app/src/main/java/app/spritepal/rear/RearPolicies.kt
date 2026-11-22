package app.spritepal.rear

import android.content.pm.ApplicationInfo
import app.spritepal.data.PetConfig

/*
 * Small pure decisions used by RearActivity, RearController and PanelService, kept here so they
 * can be unit-tested without a device.
 */

/** Where Xiaomi's rear launcher (com.xiaomi.subscreencenter) stands on this phone. */
enum class XiaomiRearAppState {
    /** Installed and allowed to run: it will come up over the pet on lock. */
    ACTIVE,
    /** Still on the phone but suspended, or uninstalled for this user with its data kept: restorable. */
    MOVED_ASIDE,
    /** Not on this phone at all. */
    ABSENT;

    companion object {
        /**
         * From the package's ApplicationInfo.flags as returned with MATCH_UNINSTALLED_PACKAGES,
         * or null when the package manager does not know it at all.
         */
        fun fromFlags(flags: Int?): XiaomiRearAppState = when {
            flags == null -> ABSENT
            flags and ApplicationInfo.FLAG_INSTALLED == 0 -> MOVED_ASIDE // `pm uninstall -k --user 0`
            flags and ApplicationInfo.FLAG_SUSPENDED != 0 -> MOVED_ASIDE // `pm suspend`
            else -> ACTIVE
        }
    }
}

/**
 * Remembers when the rear panel was last known to be lit, from display-state observations.
 * Used on lock to tell "went dark together with the front" (relight it) from "was already dark"
 * (leave it). Only an observed on -> off edge counts as "lit until now": a lock-time reading of
 * "off" on its own never makes a long-dark panel count as lit. Thread-safe.
 */
class RearPowerTracker(private val darkTogetherMs: Long) {
    private var on = false
    private var lastOnAtMs = Long.MIN_VALUE / 2

    /** A display-state reading (listener event, or the first look at start). */
    @Synchronized
    fun observe(isOn: Boolean, nowMs: Long) {
        if (isOn || on) lastOnAtMs = nowMs // on, or the edge where it just went off
        on = isOn
    }

    /** Whether the panel counts as lit at a lock at [lockMs], where [onNow] is its state then. */
    @Synchronized
    fun litAtLock(lockMs: Long, onNow: Boolean): Boolean = onNow || lockMs - lastOnAtMs <= darkTogetherMs
}

/** Window settings for the rear activity that depend on where it is. */
object RearWindowPolicy {
    /**
     * Keep the screen on only on the rear panel (MIUI powers it down after ~5 s otherwise).
     * When the system hoists the activity to the main display (keyguard), the flag would keep
     * the FRONT screen from timing out until the watchdog moves it back, or forever if it cannot.
     */
    fun keepScreenOn(onDefaultDisplay: Boolean): Boolean = !onDefaultDisplay
}

/** Which config the rear activity shows when it is created. */
object RearLaunchConfig {
    enum class Source { LAUNCH_EXTRA, PROCESS_MEMORY, SAVED }

    /**
     * The launch extra when the intent carries one; otherwise what this process showed last
     * (activity re-created in a live process); otherwise the last config the controller saved.
     * Never the bare defaults, which would put the wrong creature up for a moment and make the
     * view decode a sprite and build a world it throws away straight after.
     */
    fun choose(extraJson: String?, lastShown: PetConfig?, saved: () -> PetConfig): Pair<PetConfig, Source> = when {
        !extraJson.isNullOrBlank() -> PetConfig.fromJson(extraJson) to Source.LAUNCH_EXTRA
        lastShown != null -> lastShown to Source.PROCESS_MEMORY
        else -> saved() to Source.SAVED
    }
}
