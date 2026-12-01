package com.sleepyhead.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleepyhead.app.data.AppData
import com.sleepyhead.app.data.Insights
import com.sleepyhead.app.data.Routine
import java.time.LocalDateTime

/** Fixed colours for the sky and the history squares. */
object Palette {
    val Sun = Color(0xFFF2B66D)
    val SunLight = Color(0xFFFFD99B)
    val SunDim = Color(0xFFC08A4E)
    val SunAfter = Color(0xFF7E6043)
    val Away = Color(0xFF5B6E99)
    val LockOff = Color(0xFFB5525C)
    val Skipped = Color(0xFF3A4152)
    val Empty = Color(0xFF1E2430)
    val Ink = Color(0xFF2A1B05)
    /** Light card background on the sunrise, for dark [Ink] text. */
    val Cream = Color(0xFFFFF4E2)

    private val night = listOf(Color(0xFF10141D), Color(0xFF141A27), Color(0xFF181E2E), Color(0xFF1C2236))
    private val dawn = listOf(Color(0xFF141A2B), Color(0xFF202844), Color(0xFF4B3D58), Color(0xFFA9705A))
    private val sunrise = listOf(Color(0xFF3B4A7A), Color(0xFFC47A6A), Color(0xFFF2B66D), Color(0xFFFFD99B))

    /**
     * The sky as gradient stops, top to bottom. 0 = night, 0.25 = lock start, 1 = dawn (last step left),
     * 2 = full sunrise (done).
     * During the routine the colours stay the clean dawn colours. Only the warm band grows up the screen.
     * (Mixing navy and peach directly gives a muddy grey, so we do not do that.)
     */
    fun sky(p: Float): Array<Pair<Float, Color>> {
        val even = floatArrayOf(0f, 1f / 3f, 2f / 3f, 1f)
        return when {
            p <= START -> {
                // Night to the first light: a short fade at lock start.
                val t = (p / START).coerceIn(0f, 1f)
                val pos = dawnStops(0f)
                Array(4) { i -> lerpF(even[i], pos[i], t) to lerp(night[i], dawn[i], t) }
            }
            p <= 1f -> {
                val pos = dawnStops((p - START) / (1f - START))
                Array(4) { i -> pos[i] to dawn[i] }
            }
            else -> {
                val t = (p - 1f).coerceIn(0f, 1f)
                val pos = dawnStops(1f)
                Array(4) { i -> lerpF(pos[i], even[i], t) to lerp(dawn[i], sunrise[i], t) }
            }
        }
    }

    private const val START = 0.25f

    /** Where the dawn colours sit. At [t] = 0 they are evenly spaced. At 1 the warm band fills more of the sky. */
    private fun dawnStops(t: Float): FloatArray {
        val k = t.coerceIn(0f, 1f)
        return floatArrayOf(0f, lerpF(1f / 3f, 0.22f, k), lerpF(2f / 3f, 0.5f, k), 1f)
    }

    private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
}

/** How far the sky has come: 0 at night, up to 1 as you do steps, 2 when the morning is done. */
fun skyLevel(data: AppData, now: LocalDateTime): Float {
    val steps = Routine.stepsFor(data, now.toLocalDate())
    if (steps.isEmpty() || !Routine.inMorningWindow(data, now)) return 0f
    val log = data.logs[now.toLocalDate().toString()]
    if (log?.completedAtMillis != null) return 2f
    if (log?.skipped == true) return 0f
    val done = log?.done?.size ?: 0
    // Lock start already shows the first light. Each step adds more.
    return 0.25f + 0.75f * done / steps.size
}

/** Full-screen sky behind the content, with a sun that rises as the level grows. */
@Composable
fun SkyBackground(level: Float, modifier: Modifier = Modifier.fillMaxSize()) {
    val p by animateFloatAsState(level, tween(1600), label = "sky")
    val colors = Palette.sky(p)
    Box(modifier.background(Brush.verticalGradient(*colors))) {
        if (p > 0.05f) {
            Canvas(Modifier.fillMaxSize()) {
                val r = if (p <= 1f) size.width * 0.34f else size.width * (0.34f - 0.1f * (p - 1f))
                // From below the bottom edge (night) to just above it (dawn), then high in the sky (done).
                val y = if (p <= 1f) size.height + r * (1.1f - 0.65f * p)
                else (size.height + r * 0.45f) - (size.height * 0.75f) * (p - 1f)
                val c = Offset(size.width / 2, y)
                // A soft glow during the routine, so the text over it stays easy to read. Full sun when done.
                val a = if (p <= 1f) (p * 1.4f).coerceIn(0f, 0.6f) else (0.6f + 0.4f * (p - 1f)).coerceIn(0f, 1f)
                drawCircle(
                    Brush.radialGradient(
                        0f to Color(0xFFFFF3D6).copy(alpha = a),
                        0.4f to Palette.SunLight.copy(alpha = a),
                        0.62f to Palette.Sun.copy(alpha = a * 0.9f),
                        1f to Palette.Sun.copy(alpha = 0f),
                        center = c, radius = r * 1.45f,
                    ),
                    radius = r * 1.45f, center = c,
                )
            }
        }
    }
}

/** True inside [SunriseInk]. Cards use it to pick a light background that suits the dark ink. */
val LocalSunrise = staticCompositionLocalOf { false }

/** Dark ink on the bright sunrise, so text stays easy to read. */
@Composable
fun SunriseInk(on: Boolean, content: @Composable () -> Unit) {
    if (!on) return content()
    val cs = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = cs.copy(
            onBackground = Palette.Ink,
            onSurface = Palette.Ink,
            onSurfaceVariant = Color(0xFF5A3E1C),
            primary = Color(0xFF6B3F0F),
            secondary = Color(0xFF4A3A5C),
        ),
        typography = MaterialTheme.typography,
    ) {
        CompositionLocalProvider(LocalContentColor provides Palette.Ink, LocalSunrise provides true, content = content)
    }
}

fun cellColor(c: Insights.Cell): Color = when (c) {
    Insights.Cell.Early -> Palette.SunLight
    Insights.Cell.Mid -> Palette.Sun
    Insights.Cell.Late -> Palette.SunDim
    Insights.Cell.AfterEnd -> Palette.SunAfter
    Insights.Cell.Away -> Palette.Away
    Insights.Cell.LockOff -> Palette.LockOff
    Insights.Cell.Skipped -> Palette.Skipped
    Insights.Cell.Missed -> Color.Transparent
    Insights.Cell.Pending -> Color(0xFF181C26)
    Insights.Cell.Off -> Palette.Empty
}

/** One square of the history grids. Missed and not-yet days are outlines. */
fun Modifier.cellSquare(c: Insights.Cell, corner: Dp = 4.dp, selected: Boolean = false): Modifier {
    val shape = RoundedCornerShape(corner)
    val base = when (c) {
        // Missed is a clear outline. Not-yet days are a faint fill, so the two look different.
        Insights.Cell.Missed -> border(1.5.dp, Color(0xFF6A7388), shape)
        else -> background(cellColor(c), shape)
    }
    return if (selected) base.border(2.dp, Color.White, shape) else base
}

fun cellLabel(c: Insights.Cell): String = when (c) {
    Insights.Cell.Early, Insights.Cell.Mid, Insights.Cell.Late -> "On time"
    Insights.Cell.AfterEnd -> "Done after lock end"
    Insights.Cell.Away -> "Away from home"
    Insights.Cell.LockOff -> "Lock was off"
    Insights.Cell.Skipped -> "Skipped"
    Insights.Cell.Missed -> "Not finished"
    Insights.Cell.Off -> "Day off"
    Insights.Cell.Pending -> "Not yet"
}
