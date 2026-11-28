package app.spritepal.rear

import android.content.pm.ApplicationInfo

/** What the phone reports about the things the rear panel needs. See [RearController.status]. */
data class SetupStatus(
    val shizukuInstalled: Boolean,
    val shizukuRunning: Boolean,
    val shizukuGranted: Boolean,
    /** Xiaomi's rear launcher is installed AND allowed to run (not moved aside). */
    val xiaomiRearAppPresent: Boolean,
    val batteryUnrestricted: Boolean,
    val rearDisplayPresent: Boolean,
    /**
     * Xiaomi's rear launcher is on this phone in any form, running or moved aside. With
     * [xiaomiRearAppPresent] false: true = moved aside, can be restored; false = this phone
     * does not have it at all.
     */
    val xiaomiRearAppInstalled: Boolean = xiaomiRearAppPresent,
    /**
     * The user granted this app notification access (the system's "notification listener"
     * switch). Optional: only notifications and music on the panel need it; see
     * [RearController.openNotificationAccessSettings].
     */
    val notificationAccess: Boolean = false,
    /**
     * The user lets the panel move Xiaomi's rear launcher aside while it shows
     * ([RearController.setXiaomiAside]). It is aside only then: with the panel off it is back,
     * so [xiaomiRearApp] being active does not mean the choice was not made.
     */
    val xiaomiAsideWanted: Boolean = !xiaomiRearAppPresent && xiaomiRearAppInstalled,
) {
    val xiaomiRearApp: XiaomiRearAppState
        get() = when {
            xiaomiRearAppPresent -> XiaomiRearAppState.ACTIVE
            xiaomiRearAppInstalled -> XiaomiRearAppState.MOVED_ASIDE
            else -> XiaomiRearAppState.ABSENT
        }
}

/** Where Xiaomi's rear launcher (com.xiaomi.subscreencenter) stands on this phone. */
enum class XiaomiRearAppState {
    /** Installed and allowed to run: it will come up over the panel on lock. */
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
