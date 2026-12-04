package io.github.dovskyrick.abroll.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.dovskyrick.abroll.AppViewModel
import io.github.dovskyrick.abroll.Step

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AbRollApp(vm: AppViewModel) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.error) {
        vm.error?.let { snackbar.showSnackbar(it); vm.error = null }
    }
    BackHandler(enabled = vm.step != Step.PICK) { vm.back() }

    val title = when (vm.step) {
        Step.PICK -> "ab-roll"
        Step.ZONE -> "2 · Mark the subject"
        Step.PREVIEW -> "3 · Preview timeline"
        Step.EXPORT -> "4 · Export"
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (vm.step != Step.PICK) {
                        IconButton(onClick = { vm.back() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (vm.step) {
                Step.PICK -> PickScreen(vm)
                Step.ZONE -> ZoneScreen(vm)
                Step.PREVIEW -> PreviewScreen(vm)
                Step.EXPORT -> ExportScreen(vm)
            }
        }
    }
}
