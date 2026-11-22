package app.spritepal.feature.glance.compose

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * A Compose view that is alive exactly while it is attached, and costs nothing otherwise.
 *
 * The rear display's host is a plain Activity, and the sheets' views are built when they start to
 * show and thrown away when they are gone. So this view brings what Compose needs itself: its own
 * lifecycle and saved-state owner (resumed while attached, destroyed after), and its own
 * Recomposer on the main thread's frame clock, started on attach and cancelled on detach,
 * together with the composition. Nothing (no composition, no recomposer, no frame clock) is
 * left running once it is off screen. Single use: a detached view is not attached again.
 */
@SuppressLint("ViewConstructor")
internal class HostedComposeView(
    context: Context,
    private val content: @Composable () -> Unit,
) : AbstractComposeView(context) {

    private val owner = Owner()
    private var scope: CoroutineScope? = null
    private var recomposer: Recomposer? = null

    init {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
    }

    @Composable
    override fun Content() = content()

    override fun onAttachedToWindow() {
        val context = AndroidUiDispatcher.Main
        val r = Recomposer(context)
        val s = CoroutineScope(context + Job())
        s.launch(start = CoroutineStart.UNDISPATCHED) { r.runRecomposeAndApplyChanges() }
        recomposer = r
        scope = s
        // Before super: that is where the composition is created, with this as its parent.
        setParentCompositionContext(r)
        owner.resume()
        super.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        disposeComposition()
        recomposer?.cancel()
        scope?.cancel()
        recomposer = null
        scope = null
        owner.destroy()
    }

    private class Owner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }

        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

        fun resume() {
            if (registry.currentState == Lifecycle.State.DESTROYED) return
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            if (registry.currentState == Lifecycle.State.INITIALIZED) return
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
