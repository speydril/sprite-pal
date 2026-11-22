package app.spritepal.feature.glance.ui

import android.content.Context
import android.view.View
import androidx.compose.runtime.Composable
import app.spritepal.feature.glance.compose.HostedComposeView
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearGlass

/** The glance layer's sizes on the display [context] is on, with its [geometry]. */
internal fun glanceEnv(context: Context, geometry: RearGeometry?): GlanceEnv {
    val dm = context.resources.displayMetrics
    val width = geometry?.widthPx ?: dm.widthPixels
    val height = geometry?.heightPx ?: dm.heightPixels
    return GlanceEnv(RearGlass.of(geometry, width, dm.density), geometry, height)
}

/** A view of [content] in the glance look, composed only while it is on screen. */
internal fun glanceView(context: Context, geometry: RearGeometry?, content: @Composable () -> Unit): View {
    val env = glanceEnv(context, geometry)
    return HostedComposeView(context) { GlanceSurface(env, content) }
}
