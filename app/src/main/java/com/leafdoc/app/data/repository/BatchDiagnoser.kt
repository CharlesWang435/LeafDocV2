package com.leafdoc.app.data.repository

import android.content.Context
import com.leafdoc.app.data.local.LeafSegmentDao
import com.leafdoc.app.data.local.LeafSessionDao
import com.leafdoc.app.data.model.ImagingMethod
import com.leafdoc.app.data.model.LeafSession
import com.leafdoc.app.data.remote.ai.prompts.DiagnosisPrompt
import com.leafdoc.app.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Diagnoses saved captures one after another, so capture and diagnosis can be done separately:
 * photograph everything first, then let this run on the bench.
 *
 * Each run is an ordinary [DiagnosisRepository.analyzeLeaf] call (same model, prompt, backlight
 * correction and saved record as a run started by hand). What it plans, per capture:
 * - Group TEST is skipped.
 * - Every other capture needs 1 run with the current model and prompt.
 * - In group GROWN, the first capture of each leaf x method needs 2 (the repeat run on the same
 *   image measures the model alone).
 * Runs already saved with the current model and prompt count, so pressing it again only does
 * what is missing; captures diagnosed with an older model or prompt are run again.
 */
@Singleton
class BatchDiagnoser @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val sessionDao: LeafSessionDao,
    private val segmentDao: LeafSegmentDao,
    private val diagnosisRepository: DiagnosisRepository
) {
    data class State(
        val running: Boolean = false,
        val total: Int = 0,
        val done: Int = 0,
        val failed: Int = 0,
        val current: String? = null,
        val finishedMessage: String? = null
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null

    private data class Run(val session: LeafSession, val imagePath: String, val label: String)

    /** How many runs are still missing, without starting anything. */
    suspend fun pendingCount(): Int = plan().size

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val runs = plan()
            if (runs.isEmpty()) {
                _state.value = State(finishedMessage = "Nothing to diagnose: every capture already has its runs.")
                return@launch
            }
            _state.value = State(running = true, total = runs.size)
            var stopReason: String? = null
            for (run in runs) {
                _state.update { it.copy(current = run.label) }
                diagnosisRepository.analyzeLeaf(run.session.id, run.imagePath).onFailure { e ->
                    Timber.w("Batch: ${run.label} failed: ${e.message}")
                    _state.update { it.copy(failed = it.failed + 1) }
                    val msg = e.message.orEmpty()
                    if (msg.contains("daily quota", ignoreCase = true) || msg.contains("No internet", ignoreCase = true) ||
                        msg.contains("no credit left", ignoreCase = true) || msg.contains("API key", ignoreCase = true)
                    ) {
                        stopReason = msg
                    }
                }
                _state.update { it.copy(done = it.done + 1) }
                if (stopReason != null) break
                delay(1_000) // be gentle with the API between requests
            }
            val s = _state.value
            _state.value = s.copy(
                running = false,
                current = null,
                finishedMessage = stopReason?.let { "Stopped after ${s.done} of ${s.total}: $it" }
                    ?: "Done: ${s.done - s.failed} of ${s.total} runs saved" +
                        (if (s.failed > 0) ", ${s.failed} failed (press Diagnose all again to retry them)." else ".")
            )
        }
        job?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                val s = _state.value
                _state.value = s.copy(running = false, current = null,
                    finishedMessage = "Stopped by you after ${s.done} of ${s.total}.")
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clearMessage() {
        _state.update { it.copy(finishedMessage = null) }
    }

    private suspend fun plan(): List<Run> = withContext(Dispatchers.IO) {
        val model = diagnosisRepository.modelId
        val sessions = sessionDao.getAllSessions().first()
            .filter { it.treatment.trim().uppercase() != "TEST" }
            .sortedBy { it.createdAt }

        // First GROWN capture of each leaf x method gets the extra repeat run.
        val firstOfGroup = sessions
            .filter { it.treatment.trim().uppercase() == "GROWN" }
            .groupBy { it.leafNumber to it.imagingMethod }
            .values.mapNotNull { group -> group.minByOrNull { it.createdAt }?.id }
            .toSet()

        val first = mutableListOf<Run>()
        val repeats = mutableListOf<Run>()
        for (s in sessions) {
            val path = imagePath(s) ?: continue
            val method = ImagingMethod.fromName(s.imagingMethod)
            val have = savedRuns(s, method, model)
            val need = if (s.id in firstOfGroup) 2 else 1
            val label = "${s.treatment.trim().ifEmpty { "-" }} · Leaf ${s.leafNumber} · ${method.displayName}"
            if (have < 1) first += Run(s, path, label)
            for (i in maxOf(have, 1) until need) repeats += Run(s, path, "$label (repeat)")
        }
        // All first runs before any repeat run, so every capture has a result as early as possible.
        first + repeats
    }

    private suspend fun imagePath(s: LeafSession): String? =
        segmentDao.getSegmentsBySessionSync(s.id).firstOrNull()?.let { seg ->
            val p = seg.imagePath.lowercase()
            val ok = p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp")
            (if (ok) seg.imagePath else seg.thumbnailPath)?.takeIf { File(it).exists() }
        }

    /** Records saved in app storage for this capture with the current model and prompt. */
    private fun savedRuns(s: LeafSession, method: ImagingMethod, model: String): Int {
        val dir = File(context.filesDir, "diagnoses")
        val prefix = CaptureNaming.baseName(s, method) + "_diag_"
        return dir.listFiles { f -> f.name.startsWith(prefix) }.orEmpty().count { f ->
            val t = runCatching { f.readText() }.getOrDefault("")
            t.contains("\"model_id\": \"$model\"") && t.contains("\"prompt_version\": \"${DiagnosisPrompt.VERSION}\"")
        }
    }
}
