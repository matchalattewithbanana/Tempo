package me.avinas.tempo.ui.applemusic

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.avinas.tempo.data.applemusic.AppleMusicImportService

@HiltViewModel
class AppleMusicImportViewModel @Inject constructor(private val importer: AppleMusicImportService) :
    ViewModel() {
    private val _files = MutableStateFlow<List<Uri>>(emptyList())
    val files = _files.asStateFlow()
    private val _state = MutableStateFlow<State>(State.Ready)
    val state = _state.asStateFlow()
    private var importJob: Job? = null
    private var previewJob: Job? = null
    private val _preview = MutableStateFlow<PreviewState?>(null)
    val preview = _preview.asStateFlow()

    sealed interface PreviewState {
        data object Loading : PreviewState
        data class Ready(val preview: AppleMusicImportService.Preview) : PreviewState
        data class Failed(val problem: AppleMusicImportService.Problem) : PreviewState
    }

    private val _reportStatus = MutableStateFlow<ReportStatus?>(null)
    val reportStatus = _reportStatus.asStateFlow()

    fun exportIssues(uri: Uri) {
        val summary = when (val current = _state.value) {
            is State.Complete -> current.summary
            is State.Cancelled -> current.summary
            is State.Failed -> current.summary
            else -> return
        }
        if (summary.issues.isEmpty() || _reportStatus.value == ReportStatus.SAVING) return
        _reportStatus.value = ReportStatus.SAVING
        viewModelScope.launch {
            try {
                importer.exportIssueReport(uri, summary)
                _reportStatus.value = ReportStatus.SAVED
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _reportStatus.value = ReportStatus.FAILED
            }
        }
    }

    enum class ReportStatus { SAVING, SAVED, FAILED }

    fun selectFiles(files: List<Uri>) {
        if (_state.value != State.Ready || files.isEmpty()) return
        previewJob?.cancel()
        _files.value = files
        _preview.value = PreviewState.Loading
        previewJob = viewModelScope.launch {
            _preview.value = try {
                PreviewState.Ready(importer.preview(files))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: AppleMusicImportService.ImportException) {
                PreviewState.Failed(failure.problem)
            } catch (_: Exception) {
                PreviewState.Failed(AppleMusicImportService.Problem.UNREADABLE)
            }
        }
    }

    fun clearSelection() {
        previewJob?.cancel()
        _preview.value = null
        _files.value = emptyList()
    }

    fun start() {
        if (importJob?.isCompleted == false || _state.value != State.Ready) return
        val candidate = _preview.value as? PreviewState.Ready ?: return
        val files = _files.value
        if (files.isEmpty() || candidate.preview.eligibleRows == 0) return

        var progress = AppleMusicImportService.Summary()
        _state.value = State.Importing(progress)
        importJob = viewModelScope.launch {
            try {
                val summary = importer.importHistory(files) {
                    progress = it
                    _state.value = State.Importing(it)
                }
                _state.value = State.Complete(summary)
            } catch (e: CancellationException) {
                _state.value = State.Cancelled(progress)
                throw e
            } catch (e: AppleMusicImportService.ImportException) {
                _state.value = State.Failed(e.problem, progress)
            } catch (_: Exception) {
                _state.value = State.Failed(AppleMusicImportService.Problem.UNREADABLE, progress)
            }
        }
    }

    fun cancel() {
        importJob?.cancel()
    }

    fun reset() {
        if (_reportStatus.value == ReportStatus.SAVING) return
        _reportStatus.value = null
        clearSelection()
        _state.value = State.Ready
    }

    sealed interface State {
        data object Ready : State
        data class Importing(val summary: AppleMusicImportService.Summary) : State
        data class Complete(val summary: AppleMusicImportService.Summary) : State
        data class Cancelled(val summary: AppleMusicImportService.Summary) : State
        data class Failed(
            val problem: AppleMusicImportService.Problem,
            val summary: AppleMusicImportService.Summary
        ) : State
    }
}
