package com.jebkhata.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jebkhata.app.ui.theme.C

/*
 * The opening animation: on brand green, the app's wallet logo puts itself together
 * (body rises in, flap drops on, clasp pops, the two udhaar arrows draw themselves),
 * the name appears, and everything fades into the app. About 1.5 seconds.
 *
 * The shapes are the same paths as the launcher icon (res/drawable/ic_launcher_foreground.xml),
 * in its 108 x 108 grid. Times below are in milliseconds from the start.
 */

private const val END_MS = 1550f
private const val EXIT_START_MS = 1250f

/** Slight overshoot, so the clasp "pops" into place. */
private val PopEasing: Easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/** Progress 0..1 of a step that runs from [start] to [end] ms, with [easing]. */
private fun step(ms: Float, start: Float, end: Float, easing: Easing = FastOutSlowInEasing): Float =
    easing.transform(((ms - start) / (end - start)).coerceIn(0f, 1f))

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private val body = path("M34,40 L70,40 Q76,40 76,46 L76,70 Q76,76 70,76 L38,76 Q32,76 32,70 L32,42 Q32,40 34,40 Z")
private val flap = path("M36,34 L64,34 Q68,34 68,38 L68,40 L34,40 L34,36 Q34,34 36,34 Z")
private val pocket = path("M60,52 L76,52 L76,64 L60,64 Q56,64 56,60 L56,56 Q56,52 60,52 Z")

/** The two-way udhaar arrow, split into strokes that draw one after another: (path, start ms, end ms). */
private val arrowStrokes = listOf(
    Triple(path("M38,52 L50,52"), 520f, 700f),
    Triple(path("M46,48 L50,52 L46,56"), 660f, 800f),
    Triple(path("M50,64 L38,64"), 700f, 880f),
    Triple(path("M42,60 L38,64 L42,68"), 840f, 980f),
)

private val FlapColor = Color(0xFFDDEFE8)
private val TaglineColor = Color(0xFFCFE6DE)

/** Plays once, then calls [onFinished]. Covers the screen and ignores touches while it plays. */
@Composable
fun IntroOverlay(onFinished: () -> Unit) {
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        time.animateTo(END_MS, tween(END_MS.toInt(), easing = LinearEasing))
        onFinished()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - step(time.value, EXIT_START_MS, END_MS) }
            .background(C.brand)
            // Swallow touches so nothing underneath is tapped by accident.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.graphicsLayer {
                // A gentle zoom as it fades out, like stepping into the app.
                val s = 1f + 0.06f * step(time.value, EXIT_START_MS, END_MS)
                scaleX = s
                scaleY = s
            },
        ) {
            Canvas(Modifier.size(140.dp)) { drawLogo(time.value) }
            Spacer(Modifier.height(10.dp))
            Text(
                "JebKhata", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer {
                    val p = step(time.value, 760f, 1060f)
                    alpha = p
                    translationY = (1f - p) * 14.dp.toPx()
                },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Pocket money & udhaar", color = TaglineColor, fontSize = 15.sp,
                modifier = Modifier.graphicsLayer {
                    val p = step(time.value, 900f, 1180f)
                    alpha = p
                    translationY = (1f - p) * 10.dp.toPx()
                },
            )
        }
    }
}

/** The app's wallet logo on a brand-green circle, fully drawn. Used on the welcome and PIN screens. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(C.brand), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size).padding(size * 0.2f)) { drawLogo(END_MS) }
    }
}

private fun DrawScope.drawLogo(ms: Float) {
    // The logo spans about 44 x 42 units around (54, 55) of the icon grid. Fit it to the canvas.
    val k = size.minDimension / 50f
    withTransform({
        translate(size.width / 2f, size.height / 2f)
        scale(k, k, pivot = Offset.Zero)
        translate(-54f, -55f)
    }) {
        // 1. Wallet body rises in.
        val b = step(ms, 0f, 380f)
        if (b > 0f) {
            withTransform({
                translate(0f, (1f - b) * 10f)
                val s = 0.9f + 0.1f * b
                scale(s, s, pivot = Offset(54f, 58f))
            }) { drawPath(body, Color.White, alpha = b) }
        }

        // 2. Flap drops on top.
        val f = step(ms, 220f, 520f)
        if (f > 0f) {
            withTransform({ translate(0f, -(1f - f) * 8f) }) { drawPath(flap, FlapColor, alpha = f) }
        }

        // 3. Clasp pocket pops in.
        val c = step(ms, 380f, 640f, PopEasing)
        if (c > 0f) {
            withTransform({ scale(c, c, pivot = Offset(66f, 58f)) }) {
                drawPath(pocket, C.brand)
                drawCircle(Color.White, radius = 2.5f, center = Offset(63f, 58f))
            }
        }

        // 4. The udhaar arrows draw themselves, stroke by stroke.
        val stroke = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val measure = PathMeasure()
        for ((p, start, end) in arrowStrokes) {
            val t = step(ms, start, end)
            if (t <= 0f) continue
            measure.setPath(p, false)
            val part = Path()
            measure.getSegment(0f, measure.length * t, part, true)
            drawPath(part, C.brand, style = stroke)
        }
    }
}
