package app.spritepal.ui

import android.annotation.SuppressLint
import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.spritepal.R
import app.spritepal.feature.pet.PetConfig
import app.spritepal.feature.pet.view.PetView
import app.spritepal.rear.RearClock
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearSignals
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext

/**
 * The live preview, shaped like the rear panel. The [PetView] is laid out at the rear panel's
 * own pixel size and scaled to fit, so creature size, room to roam and the lens keep-out look
 * the same as on the back, whatever the front screen's resolution.
 */
@Composable
fun PreviewPanel(config: PetConfig, showClock: Boolean, live: LiveState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // Only the clock is previewed: notifications and music are the phone's, not samples.
    // Remembered: a new instance would make the update below hand it to the view again, which
    // draws a frame for it.
    val is24h = DateFormat.is24HourFormat(context)
    val signals = remember(showClock, is24h) { if (showClock) RearSignals(clock = RearClock(is24h)) else RearSignals.NONE }
    val ref = RearGeometry.XIAOMI_17_PRO
    // Percent corners are relative to the shorter side (the height here).
    val shape = RoundedCornerShape(percent = ref.cornerRadiusPx * 100 / ref.heightPx)
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(ref.widthPx.toFloat() / ref.heightPx)
            .clip(shape)
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { RearSizedPetFrame(it) },
            update = {
                it.petView.setConfig(config)
                it.petView.setSignals(signals)
            },
            modifier = Modifier.fillMaxSize(),
        )
        LensHint(Modifier.fillMaxSize())
        if (live != LiveState.OFF) LiveBadge(live, Modifier.align(Alignment.BottomEnd).padding(bottom = 12.dp, end = 22.dp))
    }
}

/** Holds a [PetView] at exactly the rear panel's size and scales it to whatever this frame gets. */
@SuppressLint("ViewConstructor")
private class RearSizedPetFrame(context: Context) : FrameLayout(context) {
    private val ref = RearGeometry.XIAOMI_17_PRO
    val petView = PetView(context).apply {
        setRearFacing(false)
        setKeepOut(ref.lensRightPx, ref.backBandPx)
        setCorner(ref.cornerRadiusPx)
        pivotX = 0f
        pivotY = 0f
    }

    init {
        clipChildren = true
        addView(petView, LayoutParams(ref.widthPx, ref.heightPx))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        petView.scaleX = w.toFloat() / ref.widthPx
        petView.scaleY = h.toFloat() / ref.heightPx
    }
}

/** Shades the lens column and sketches the lenses; touches pass straight through. */
@Composable
private fun LensHint(modifier: Modifier) {
    val ref = RearGeometry.XIAOMI_17_PRO
    Canvas(modifier) {
        val lensW = size.width * ref.lensRightPx / ref.widthPx
        drawRect(
            brush = Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.42f), 1f to Color.Black.copy(alpha = 0.16f), endX = lensW),
            size = Size(lensW, size.height),
        )
        val dash = 3.dp.toPx()
        drawLine(
            color = Color.White.copy(alpha = 0.22f),
            start = Offset(lensW, 0f),
            end = Offset(lensW, size.height),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
        )
        val r = lensW * 0.15f
        val cx = lensW * 0.5f
        for (fy in floatArrayOf(0.26f, 0.52f, 0.78f)) {
            val c = Offset(cx, size.height * fy)
            drawCircle(Color.Black.copy(alpha = 0.22f), r, c)
            drawCircle(Color.White.copy(alpha = 0.12f), r, c, style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun LiveBadge(live: LiveState, modifier: Modifier) {
    val waiting = live == LiveState.WAITING
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (waiting) Pal.TextFaint else Pal.Accent))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(if (waiting) R.string.preview_waiting else R.string.preview_live),
            style = MaterialTheme.typography.labelSmall,
            color = Pal.Text,
        )
    }
}
