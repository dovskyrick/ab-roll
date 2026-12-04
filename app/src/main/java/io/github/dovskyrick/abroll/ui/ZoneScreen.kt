package io.github.dovskyrick.abroll.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.dovskyrick.abroll.AppViewModel
import io.github.dovskyrick.abroll.Step
import io.github.dovskyrick.abroll.engine.NormRect
import kotlin.math.hypot

@Composable
fun ZoneScreen(vm: AppViewModel) {
    val a = vm.aRoll ?: return
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "Drag the box over the person (face and torso). B-roll will never cover it. Drag the corners to resize.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(a.aspect).background(Color.DarkGray)) {
                a.frame?.let {
                    Image(it.asImageBitmap(), "Middle frame of the video", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                }
                ZoneEditor(vm.zone, vm::updateZone, Modifier.fillMaxSize())
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { vm.updateZone(NormRect.DEFAULT_SUBJECT) }) { Text("Reset") }
            Button(onClick = { vm.step = Step.PREVIEW }, modifier = Modifier.weight(1f)) { Text("Next: preview timeline") }
        }
    }
}

private const val MIN_SIDE = 0.08f

/** A draggable / resizable rectangle in normalized coordinates. */
@Composable
fun ZoneEditor(zone: NormRect, onChange: (NormRect) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(zone)
    val emit by rememberUpdatedState(onChange)
    val handleRadius = with(LocalDensity.current) { 32.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary

    Canvas(
        modifier.pointerInput(Unit) {
            // 0 = none, 1 = move, 2 = top-left, 3 = top-right, 4 = bottom-left, 5 = bottom-right
            var mode = 0
            detectDragGestures(
                onDragStart = { p ->
                    val r = current
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    fun near(x: Float, y: Float) = hypot(p.x - x * w, p.y - y * h) <= handleRadius
                    mode = when {
                        near(r.left, r.top) -> 2
                        near(r.right, r.top) -> 3
                        near(r.left, r.bottom) -> 4
                        near(r.right, r.bottom) -> 5
                        p.x / w in r.left..r.right && p.y / h in r.top..r.bottom -> 1
                        else -> 0
                    }
                },
                onDragEnd = { mode = 0 },
                onDragCancel = { mode = 0 },
                onDrag = { change, d ->
                    if (mode == 0) return@detectDragGestures
                    change.consume()
                    val dx = d.x / size.width; val dy = d.y / size.height
                    val r = current
                    val next = when (mode) {
                        1 -> {
                            val mx = dx.coerceIn(-r.left, 1f - r.right)
                            val my = dy.coerceIn(-r.top, 1f - r.bottom)
                            r.offset(mx, my)
                        }
                        2 -> r.copy(left = (r.left + dx).coerceIn(0f, r.right - MIN_SIDE), top = (r.top + dy).coerceIn(0f, r.bottom - MIN_SIDE))
                        3 -> r.copy(right = (r.right + dx).coerceIn(r.left + MIN_SIDE, 1f), top = (r.top + dy).coerceIn(0f, r.bottom - MIN_SIDE))
                        4 -> r.copy(left = (r.left + dx).coerceIn(0f, r.right - MIN_SIDE), bottom = (r.bottom + dy).coerceIn(r.top + MIN_SIDE, 1f))
                        else -> r.copy(right = (r.right + dx).coerceIn(r.left + MIN_SIDE, 1f), bottom = (r.bottom + dy).coerceIn(r.top + MIN_SIDE, 1f))
                    }
                    emit(next)
                },
            )
        },
    ) {
        val w = size.width; val h = size.height
        val l = zone.left * w; val t = zone.top * h; val r = zone.right * w; val b = zone.bottom * h
        val dim = Color(0x66000000)
        // Dim everything outside the box: that is where B-roll will go.
        drawRect(dim, Offset(0f, 0f), Size(w, t))
        drawRect(dim, Offset(0f, b), Size(w, h - b))
        drawRect(dim, Offset(0f, t), Size(l, b - t))
        drawRect(dim, Offset(r, t), Size(w - r, b - t))
        drawRect(accent, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 3.dp.toPx()))
        for ((x, y) in listOf(l to t, r to t, l to b, r to b)) {
            drawCircle(Color.White, radius = 10.dp.toPx(), center = Offset(x, y))
            drawCircle(accent, radius = 7.dp.toPx(), center = Offset(x, y))
        }
    }
}
