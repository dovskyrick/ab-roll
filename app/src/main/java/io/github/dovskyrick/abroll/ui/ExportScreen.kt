package io.github.dovskyrick.abroll.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.dovskyrick.abroll.AppViewModel

@Composable
fun ExportScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Render .mp4", style = MaterialTheme.typography.titleMedium)
                Text(
                    "On-device rendering (Media3 Transformer) arrives in milestone M4. " +
                        "This development build stops at the timeline preview.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("Export .mp4 (coming in M4)") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Report a problem", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Copies the exact plan (seed, box, every placement) so the bug can be reproduced.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(onClick = {
                    val cm = ctx.getSystemService(ClipboardManager::class.java)
                    cm.setPrimaryClip(ClipData.newPlainText("ab-roll plan", vm.planAsText()))
                    Toast.makeText(ctx, "Plan copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy plan to clipboard") }
            }
        }
    }
}
