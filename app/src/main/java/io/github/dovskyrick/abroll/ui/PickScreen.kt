package io.github.dovskyrick.abroll.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.dovskyrick.abroll.AppViewModel
import io.github.dovskyrick.abroll.PeakState
import io.github.dovskyrick.abroll.Step
import io.github.dovskyrick.abroll.engine.AssetKind
import io.github.dovskyrick.abroll.fmtTime
import io.github.dovskyrick.abroll.media.BRoll

@Composable
fun PickScreen(vm: AppViewModel) {
    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.setARoll(uri)
    }
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        vm.addBRolls(uris)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            "Overlay your B-roll on a talking-head video, synced to the beat. Everything stays on this phone.",
            style = MaterialTheme.typography.bodyMedium,
        )

        // ---- A-roll ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1 · A-roll (main video)", style = MaterialTheme.typography.titleMedium)
                val a = vm.aRoll
                if (vm.loadingARoll) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (a != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        a.frame?.let {
                            Image(
                                it.asImageBitmap(), null,
                                Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Spacer(Modifier.width(12.dp))
                        }
                        Column {
                            Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Text("${fmtTime(a.durationMs)} · ${a.width}×${a.height}", style = MaterialTheme.typography.bodySmall)
                            when (val p = vm.peakState) {
                                PeakState.Idle -> {}
                                PeakState.Running -> Text("Listening for beats…", style = MaterialTheme.typography.bodySmall)
                                is PeakState.Done -> Text(
                                    "${p.analysis.peaks.size} beats found in ${"%.1f".format(p.analysis.tookMs / 1000f)} s",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                is PeakState.Failed -> Text(
                                    "Beat detection failed: ${p.message}. B-roll will still be spread evenly.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                    if (vm.peakState == PeakState.Running) LinearProgressIndicator(Modifier.fillMaxWidth())
                    (vm.peakState as? PeakState.Done)?.let { BeatStrip(it.analysis.envelope, it.analysis.peaks, a.durationMs) }
                }
                val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                if (a == null) Button(onClick = { pickA.launch(req) }) { Text("Choose A-roll video") }
                else OutlinedButton(onClick = { pickA.launch(req) }) { Text("Change video") }
            }
        }

        // ---- B-roll ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("B-roll (${vm.bRolls.size})", style = MaterialTheme.typography.titleMedium)
                Text("Images and short clips. Tip: about one item per 4–6 seconds of video looks best.", style = MaterialTheme.typography.bodySmall)
                if (vm.loadingBRoll > 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (vm.bRolls.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.bRolls, key = { it.asset.id }) { b -> BRollTile(b) { vm.removeBRoll(b) } }
                    }
                }
                OutlinedButton(onClick = {
                    pickB.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add images / clips")
                }
            }
        }

        Button(
            onClick = { vm.step = Step.ZONE },
            enabled = vm.aRoll != null && vm.bRolls.isNotEmpty() && vm.peakState != PeakState.Running,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Next: mark the subject") }
    }
}

@Composable
private fun BRollTile(b: BRoll, onRemove: () -> Unit) {
    Box(Modifier.size(84.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        b.thumb?.let { Image(it.asImageBitmap(), b.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (b.asset.kind == AssetKind.VIDEO) {
            Text(
                "▶ ${fmtTime(b.asset.naturalDurationMs ?: 0)}",
                color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(horizontal = 4.dp),
            )
        }
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
            Icon(
                Icons.Default.Close, "Remove", tint = Color.White,
                modifier = Modifier.size(18.dp).background(Color(0x99000000), RoundedCornerShape(50)),
            )
        }
    }
}

/** Debug view for Gate M1: onset envelope with detected beats as ticks. */
@Composable
fun BeatStrip(envelope: FloatArray, peaks: List<Long>, durationMs: Long) {
    val wave = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val tick = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(56.dp)) {
        val h = size.height
        if (envelope.isNotEmpty()) {
            val bw = size.width / envelope.size
            envelope.forEachIndexed { i, v ->
                val bh = v.coerceIn(0f, 1f) * h * 0.8f
                drawLine(wave, Offset(i * bw, h), Offset(i * bw, h - bh), strokeWidth = maxOf(1f, bw))
            }
        }
        if (durationMs > 0) for (p in peaks) {
            val x = p.toFloat() / durationMs * size.width
            drawLine(tick, Offset(x, 0f), Offset(x, h * 0.25f), strokeWidth = 2f)
        }
    }
}
