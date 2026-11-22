package app.spritepal.feature.pet.hud

import app.spritepal.rear.RearClock
import app.spritepal.rear.RearSignals
import app.spritepal.stage.Hud
import app.spritepal.stage.HudClock
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Decides what the creature's world shows besides the creature: the clock in the sky, in the
 * phone's 12- or 24-hour format, when the signals carry one (the user may switch it off).
 * Notifications and music are not drawn in the world; they live in the rear display's native
 * layer. Pure: time comes in as arguments. An equal [Hud] means nothing to redraw.
 *
 * Asked on every simulation step, so the last [Hud] is kept and handed out again (the same
 * instance) until what it shows changes: the minute, the date, or the clock in the signals.
 */
class HudPresenter {
    private var signals = RearSignals.NONE

    private var cached: Hud? = null
    private var cachedClock: RearClock? = null
    private var cachedHour = -1
    private var cachedMinute = -1
    private var cachedDate: LocalDate? = null

    fun setSignals(s: RearSignals) {
        signals = s
    }

    /** What the HUD shows at local time [hour]:[minute] on [date]. */
    fun hud(hour: Int, minute: Int, date: LocalDate): Hud {
        val clock = signals.clock ?: return Hud.NONE
        val last = cached
        if (last != null && clock == cachedClock && hour == cachedHour && minute == cachedMinute && date == cachedDate) {
            return last
        }
        return Hud(clock = ClockText.clock(hour, minute, date, clock.use24Hour)).also {
            cached = it
            cachedClock = clock
            cachedHour = hour
            cachedMinute = minute
            cachedDate = date
        }
    }
}

/** The clock as the HUD shows it. English abbreviations: the pixel font has Latin letters only. */
object ClockText {
    private val DAYS = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    private val MONTHS = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "09:41" / "21:41" in 24-hour form; "9:41" + "PM" in 12-hour form. */
    fun clock(hour: Int, minute: Int, date: LocalDate, use24Hour: Boolean): HudClock {
        val mm = minute.toString().padStart(2, '0')
        val time: String
        val suffix: String
        if (use24Hour) {
            time = "${hour.toString().padStart(2, '0')}:$mm"
            suffix = ""
        } else {
            val h12 = if (hour % 12 == 0) 12 else hour % 12
            time = "$h12:$mm"
            suffix = if (hour < 12) "AM" else "PM"
        }
        return HudClock(time, suffix, date(date))
    }

    /** "Sat 22 Nov". */
    fun date(d: LocalDate): String =
        "${DAYS[d.dayOfWeek.value - DayOfWeek.MONDAY.value]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
}
