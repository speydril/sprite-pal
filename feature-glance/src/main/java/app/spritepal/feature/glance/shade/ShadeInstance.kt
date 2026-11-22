package app.spritepal.feature.glance.shade

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.spritepal.feature.glance.ui.glanceView
import app.spritepal.rear.FreshNotifications
import app.spritepal.rear.NotificationActions
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearNotification
import app.spritepal.rear.RearSheetHost
import app.spritepal.rear.RearSheetInstance
import app.spritepal.rear.RearSignals

/**
 * The notification shade as a live sheet. It follows every snapshot while closed, to peek when
 * something arrives (never over the open shade: the list itself updates then) and to have the
 * list ready; its view exists only while open.
 */
internal class ShadeInstance(private val host: RearSheetHost) : RearSheetInstance, ShadeUi {
    private val model = ShadeModel()
    private val fresh = FreshNotifications()
    private val planner = PeekPlanner()
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { publish() }
    private var geometry: RearGeometry? = null
    private var enabled = true
    private var listState: LazyListState? = null

    // What the views read (Compose state: cheap to write while nobody is looking).
    override var items: List<RearNotification> by mutableStateOf(emptyList())
        private set
    override var anyClearable: Boolean by mutableStateOf(false)
        private set
    private val peek = mutableStateOf<PeekPlanner.Peek?>(null)

    /** Openable unless notifications are switched off in Settings. */
    override val canOpen: Boolean get() = enabled

    override fun onGeometry(geometry: RearGeometry?) {
        this.geometry = geometry
    }

    override fun onSignals(signals: RearSignals) {
        enabled = signals.notificationsEnabled
        if (!enabled && host.isOpen) host.close()
        model.setItems(signals.notifications, now())
        publish()
        val arrivals = fresh.update(signals.notifications)
        if (peek.value != null) {
            // Dismissed on the phone meanwhile: off the card; nothing left, no card.
            peek.value = planner.retain(signals.notifications.mapTo(HashSet()) { it.key })
            if (peek.value == null) host.withdrawPeek()
        }
        if (arrivals.isNotEmpty() && !host.isOpen) showPeek(arrivals)
    }

    private fun showPeek(arrivals: List<RearNotification>) {
        peek.value = planner.arrive(arrivals)
        val shown = host.peek(PEEK_MS) { context -> glanceView(context, geometry) { PeekContent(peek) } }
        if (!shown) {
            planner.clear()
            peek.value = null
        }
    }

    override fun onPeekGone() {
        planner.clear()
        peek.value = null
    }

    override fun createView(context: Context): View {
        val state = LazyListState()
        listState = state
        publish()
        return glanceView(context, geometry) { ShadeContent(this, state) }
    }

    override fun onViewDestroyed() {
        listState = null
    }

    /** Dragging toward the top: the list scrolls on while it has more below. */
    override fun canScrollTowardEdge(): Boolean = listState?.canScrollForward == true

    // ---- ShadeUi

    override fun dismiss(key: String) {
        if (!model.dismiss(key, now())) return
        host.requestAction(NotificationActions.DISMISS, key)
        publish()
    }

    override fun clearAll() {
        if (model.dismissAll(now()).isEmpty()) return
        host.requestAction(NotificationActions.DISMISS_ALL)
        publish()
    }

    override fun emptyShown() = host.close()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
    }

    private fun publish() {
        val t = now()
        items = model.visible(t)
        anyClearable = model.anyClearable
        handler.removeCallbacks(refresh)
        // A swiped one the phone did not drop comes back by itself.
        model.nextExpiryAt()?.let { handler.postDelayed(refresh, (it - t).coerceAtLeast(0L) + 1L) }
    }

    private fun now() = SystemClock.uptimeMillis()

    private companion object {
        const val PEEK_MS = 4_000L
    }
}
