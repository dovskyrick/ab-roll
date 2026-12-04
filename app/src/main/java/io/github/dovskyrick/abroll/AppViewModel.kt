package io.github.dovskyrick.abroll

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.dovskyrick.abroll.engine.NormRect
import io.github.dovskyrick.abroll.engine.ScheduleResult
import io.github.dovskyrick.abroll.engine.Scheduler
import io.github.dovskyrick.abroll.media.ARoll
import io.github.dovskyrick.abroll.media.AudioAnalysis
import io.github.dovskyrick.abroll.media.AudioPeakExtractor
import io.github.dovskyrick.abroll.media.BRoll
import io.github.dovskyrick.abroll.media.MediaProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

enum class Step { PICK, ZONE, PREVIEW, EXPORT }

sealed interface PeakState {
    data object Idle : PeakState
    data object Running : PeakState
    class Done(val analysis: AudioAnalysis) : PeakState
    class Failed(val message: String) : PeakState
}

/** All app state lives here, so it survives screen rotation. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    var step by mutableStateOf(Step.PICK)
    var aRoll by mutableStateOf<ARoll?>(null); private set
    var loadingARoll by mutableStateOf(false); private set
    val bRolls = mutableStateListOf<BRoll>()
    var loadingBRoll by mutableStateOf(0); private set
    var peakState by mutableStateOf<PeakState>(PeakState.Idle); private set
    var zone by mutableStateOf(NormRect.DEFAULT_SUBJECT)
    var seed by mutableLongStateOf(1L); private set
    var schedule by mutableStateOf<ScheduleResult?>(null); private set
    var error by mutableStateOf<String?>(null)

    private var peakJob: Job? = null
    private var nextId = 0

    val peaks: List<Long> get() = (peakState as? PeakState.Done)?.analysis?.peaks ?: emptyList()

    fun setARoll(uri: Uri) {
        viewModelScope.launch {
            loadingARoll = true
            try {
                aRoll = withContext(Dispatchers.IO) { MediaProbe.probeARoll(ctx, uri) }
                schedule = null
                analyzeAudio(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Could not open that video: ${e.message}"
            } finally {
                loadingARoll = false
            }
        }
    }

    private fun analyzeAudio(uri: Uri) {
        peakJob?.cancel()
        peakState = PeakState.Running
        peakJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val scope = this
                    AudioPeakExtractor.analyze(ctx, uri) { !scope.isActive }
                }
                peakState = PeakState.Done(result)
                schedule = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                peakState = PeakState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun addBRolls(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            loadingBRoll += uris.size
            for (uri in uris) {
                try {
                    val b = withContext(Dispatchers.IO) { MediaProbe.probeBRoll(ctx, uri, "b${nextId++}") }
                    bRolls.add(b)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = "Skipped one file: ${e.message}"
                } finally {
                    loadingBRoll--
                }
            }
            schedule = null
        }
    }

    fun removeBRoll(b: BRoll) {
        bRolls.remove(b)
        schedule = null
    }

    fun updateZone(z: NormRect) {
        zone = z
        schedule = null
    }

    fun buildSchedule() {
        val a = aRoll ?: return
        schedule = Scheduler().schedule(a.durationMs, peaks, bRolls.map { it.asset }, zone, a.aspect, seed)
    }

    fun reroll() {
        seed = (seed * 7919 + 104_729) % 100_000
        buildSchedule()
    }

    fun bRollById(id: String): BRoll? = bRolls.firstOrNull { it.asset.id == id }

    fun back() {
        step = when (step) {
            Step.PICK -> Step.PICK
            Step.ZONE -> Step.PICK
            Step.PREVIEW -> Step.ZONE
            Step.EXPORT -> Step.PREVIEW
        }
    }

    /** Plain-text plan for bug reports (HIL: "send the seed"). */
    fun planAsText(): String {
        val a = aRoll ?: return ""
        val s = schedule ?: return ""
        return buildString {
            appendLine("ab-roll plan · seed $seed · ${a.width}x${a.height} · ${fmtTime(a.durationMs)} · ${peaks.size} beats")
            appendLine("zone ${"%.2f,%.2f,%.2f,%.2f".format(zone.left, zone.top, zone.right, zone.bottom)}")
            appendLine("stats mean=${"%.2f".format(s.stats.meanConcurrency)} max=${s.stats.maxConcurrency} at4=${"%.1f".format(s.stats.fractionAtFour * 100)}%")
            for (p in s.placements) {
                val name = bRollById(p.assetId)?.name ?: p.assetId
                appendLine("${fmtTime(p.startMs)}–${fmtTime(p.endMs)} ${p.size} $name @ ${"%.2f,%.2f".format(p.rect.left, p.rect.top)}")
            }
            if (s.skipped.isNotEmpty()) appendLine("skipped: ${s.skipped.joinToString { bRollById(it)?.name ?: it }}")
        }
    }
}

fun fmtTime(ms: Long): String {
    val s = ms / 1000
    return "%d:%02d.%d".format(s / 60, s % 60, (ms % 1000) / 100)
}
