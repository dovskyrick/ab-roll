package io.github.dovskyrick.abroll.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.dovskyrick.abroll.AppViewModel
import io.github.dovskyrick.abroll.Step
import io.github.dovskyrick.abroll.engine.Placement
import io.github.dovskyrick.abroll.fmtTime
import kotlin.math.min

@Composable
fun PreviewScreen(vm: AppViewModel) {
    val a = vm.aRoll ?: return
    LaunchedEffect(Unit) { if (vm.schedule == null) vm.buildSchedule() }
    val schedule = vm.schedule ?: return
    var t by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }

    // Simple preview "player": advances the clock; the A-roll is shown as its still frame.
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (playing) {
            val now = withFrameMillis { it }
            t += now - last
            last = now
            if (t >= a.durationMs) { t = a.durationMs; playing = false }
        }
    }

    val thumbs = remember(vm.bRolls.toList()) { vm.bRolls.associate { it.asset.id to it.thumb?.asImageBitmap() } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Frame map at time t ----
        Box(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(a.aspect).background(Color.DarkGray)) {
                a.frame?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
                FrameOverlay(schedule.placements, thumbs, vm, t)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (t >= a.durationMs) t = 0
                playing = !playing
            }) { Icon(Icons.Default.PlayArrow, if (playing) "Pause" else "Play") }
            Text("${fmtTime(t)} / ${fmtTime(a.durationMs)}", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            val onScreen = schedule.placements.count { it.activeAt(t) }
            Text("· $onScreen on screen", style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = t.toFloat(),
            onValueChange = { playing = false; t = it.toLong() },
            valueRange = 0f..a.durationMs.toFloat().coerceAtLeast(1f),
        )

        // ---- Timeline strip ----
        TimelineStrip(schedule.placements, vm.peaks, a.durationMs, t) { t = it; playing = false }
        Legend()

        // ---- Stats ----
        val s = schedule.stats
        Text(
            "Seed ${vm.seed} · ${schedule.placements.size} placed · average on screen ${"%.1f".format(s.meanConcurrency)} · " +
                "max ${s.maxConcurrency} · ≤2 on screen ${"%.0f".format(s.fractionAtMostTwo * 100)}% of the time · " +
                "4 on screen ${"%.1f".format(s.fractionAtFour * 100)}%",
            style = MaterialTheme.typography.bodySmall,
        )
        if (schedule.skipped.isNotEmpty()) {
            Text(
                "${schedule.skipped.size} item(s) didn't fit: the video is too short for this many, or the box leaves too little room.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = { vm.reroll(); playing = false }) {
                Icon(Icons.Default.Refresh, null)
                Spacer(Modifier.width(6.dp))
                Text("Re-roll")
            }
            Button(onClick = { vm.step = Step.EXPORT }, modifier = Modifier.weight(1f)) { Text("Next: export") }
        }
    }
}

/** Visibility 0..1 at time t, including fade-in / fade-out. */
private fun alphaAt(p: Placement, t: Long): Float {
    if (!p.activeAt(t)) return 0f
    val fin = if (p.fadeInMs > 0) (t - p.startMs).toFloat() / p.fadeInMs else 1f
    val fout = if (p.fadeOutMs > 0) (p.endMs - t).toFloat() / p.fadeOutMs else 1f
    return min(1f, min(fin, fout)).coerceIn(0f, 1f)
}

@Composable
private fun FrameOverlay(placements: List<Placement>, thumbs: Map<String, ImageBitmap?>, vm: AppViewModel, t: Long) {
    val zoneColor = Color(0xFFFF5252)
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val z = vm.zone
        drawRect(
            zoneColor, Offset(z.left * w, z.top * h), Size(z.width * w, z.height * h),
            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))),
        )
        for (p in placements) {
            val alpha = alphaAt(p, t)
            if (alpha <= 0f) continue
            // Entrance: scale 0.9 → 1.0 during the fade-in.
            val grow = 0.9f + 0.1f * min(1f, (t - p.startMs).toFloat() / p.fadeInMs.coerceAtLeast(1))
            val cw = p.rect.width * w * grow; val ch = p.rect.height * h * grow
            val cx = p.rect.centerX * w; val cy = p.rect.centerY * h
            val dst = IntOffset((cx - cw / 2).toInt(), (cy - ch / 2).toInt())
            val dstSize = IntSize(cw.toInt().coerceAtLeast(1), ch.toInt().coerceAtLeast(1))
            val img = thumbs[p.assetId]
            if (img != null) {
                // Centre-crop the thumbnail to the rectangle's shape.
                val target = dstSize.width.toFloat() / dstSize.height
                val src = img.width.toFloat() / img.height
                val (sw, sh) = if (src > target) (img.height * target).toInt() to img.height else img.width to (img.width / target).toInt()
                drawImage(
                    img,
                    srcOffset = IntOffset((img.width - sw) / 2, (img.height - sh) / 2),
                    srcSize = IntSize(sw.coerceAtLeast(1), sh.coerceAtLeast(1)),
                    dstOffset = dst, dstSize = dstSize, alpha = alpha,
                )
            } else {
                drawRect(SizeColors.getValue(p.size.name).copy(alpha = alpha * 0.8f), Offset(dst.x.toFloat(), dst.y.toFloat()), Size(cw, ch))
            }
            drawRect(Color.White.copy(alpha = alpha), Offset(dst.x.toFloat(), dst.y.toFloat()), Size(cw, ch), style = Stroke(1.dp.toPx()))
        }
    }
}

/** Lanes of coloured bars (one per element), beat ticks on top, and the playhead. Tap to seek. */
@Composable
private fun TimelineStrip(placements: List<Placement>, peaks: List<Long>, durationMs: Long, t: Long, onSeek: (Long) -> Unit) {
    // Greedy lane assignment: first lane whose last element has ended.
    val lanes = remember(placements) {
        val laneEnds = ArrayList<Long>()
        placements.map { p ->
            var lane = laneEnds.indexOfFirst { it <= p.startMs }
            if (lane < 0) { laneEnds.add(p.endMs); lane = laneEnds.lastIndex } else laneEnds[lane] = p.endMs
            lane
        }
    }
    val laneCount = (lanes.maxOrNull() ?: 0) + 1
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val head = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surfaceVariant
    Canvas(
        Modifier.fillMaxWidth().height((24 + 22 * laneCount).dp)
            .pointerInput(durationMs) {
                detectTapGestures { o -> onSeek((o.x / size.width * durationMs).toLong().coerceIn(0, durationMs)) }
            },
    ) {
        val w = size.width
        val top = 18.dp.toPx()
        val laneH = 22.dp.toPx()
        drawRect(bg, Offset(0f, top), Size(w, size.height - top))
        if (durationMs <= 0) return@Canvas
        for (p in peaks) {
            val x = p.toFloat() / durationMs * w
            drawLine(tick, Offset(x, 2f), Offset(x, top - 4f), strokeWidth = 1.5f)
        }
        placements.forEachIndexed { i, p ->
            val x0 = p.startMs.toFloat() / durationMs * w
            val x1 = p.endMs.toFloat() / durationMs * w
            val y = top + lanes[i] * laneH + 3.dp.toPx()
            drawRoundRect(
                SizeColors.getValue(p.size.name), Offset(x0, y), Size(x1 - x0, laneH - 6.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
        val hx = t.toFloat() / durationMs * w
        drawLine(head, Offset(hx, 0f), Offset(hx, size.height), strokeWidth = 2.dp.toPx())
    }
}

@Composable
private fun Legend() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((k, label) in listOf("S" to "small", "M" to "medium", "L" to "large")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(SizeColors.getValue(k)))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
        Text("· ticks = beats", style = MaterialTheme.typography.labelSmall)
    }
}
