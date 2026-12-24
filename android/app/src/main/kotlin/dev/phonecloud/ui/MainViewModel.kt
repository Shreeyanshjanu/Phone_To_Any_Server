package dev.phonecloud.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.phonecloud.data.AppSettings
import dev.phonecloud.data.ProjectFileEntry
import dev.phonecloud.data.ProjectRecord
import dev.phonecloud.data.ProjectRepository
import dev.phonecloud.data.ProjectTemplate
import dev.phonecloud.data.SettingsStore
import dev.phonecloud.data.WorkerSlotState
import dev.phonecloud.worker.WorkerSupervisor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UiState(
    val projects: List<ProjectRecord> = emptyList(),
    val slots: List<WorkerSlotState> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val selectedProjectId: String? = null,
    val files: List<ProjectFileEntry> = emptyList(),
    val editingPath: String? = null,
    val editingContent: String = "",
    val logs: String = "",
    val sqlQuery: String = "SELECT name FROM sqlite_master WHERE type='table'",
    val sqlResult: String = "",
    val envDraft: String = "",
    val envError: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null
) {
    val selectedProject: ProjectRecord?
        get() = projects.firstOrNull { it.id == selectedProjectId }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: ProjectRepository,
    private val supervisor: WorkerSupervisor,
    private val settingsStore: SettingsStore
) : ViewModel() {

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.projects.collect { list ->
                _state.update { current ->
                    val selected = current.selectedProjectId?.let { id -> list.firstOrNull { it.id == id } }
                    current.copy(
                        projects = list,
                        envDraft = if (current.selectedProjectId != null && current.envDraft.isEmpty() && selected != null) {
                            selected.envText
                        } else {
                            current.envDraft
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            supervisor.slots.collect { slots ->
                _state.update { it.copy(slots = slots) }
            }
        }
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            repository.refresh()
            supervisor.refresh()
        }
    }

    fun clearFeedback() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun openProject(projectId: String) {
        val project = _state.value.projects.firstOrNull { it.id == projectId } ?: return
        _state.update {
            it.copy(
                selectedProjectId = projectId,
                envDraft = project.envText,
                envError = null,
                editingPath = null,
                editingContent = "",
                sqlResult = "",
                logs = ""
            )
        }
        viewModelScope.launch {
            refreshProjectDetails(project)
        }
    }

    fun closeProject() {
        _state.update {
            it.copy(selectedProjectId = null, editingPath = null, editingContent = "")
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            repository.refresh()
            supervisor.refresh()
            _state.value.selectedProject?.let { refreshProjectDetails(it) }
        }
    }

    fun refreshLogs() {
        val project = _state.value.selectedProject ?: return
        viewModelScope.launch {
            val logs = repository.readLogs(project)
            _state.update { it.copy(logs = logs) }
        }
    }

    fun clearLogs() {
        val project = _state.value.selectedProject ?: return
        viewModelScope.launch {
            repository.clearLogs(project)
            _state.update { it.copy(logs = "", message = "Logs cleared") }
        }
    }

    fun createFromTemplate(template: ProjectTemplate, customTitle: String? = null, onCreated: (String) -> Unit = {}) {
        runAction("Created ${template.title}") {
            val record = repository.createFromTemplate(template, customTitle)
            onCreated(record.id)
        }
    }

    fun importProject(uri: Uri, onCreated: (String) -> Unit = {}) {
        runAction("Project imported") {
            val record = repository.importFromUri(uri)
            onCreated(record.id)
        }
    }

    fun startProject(project: ProjectRecord) {
        val settings = _state.value.settings
        runAction("Starting ${project.title}…") {
            supervisor.startProject(project, settings.bindHost, settings.sessionMinutes)
        }
    }

    fun stopProject(projectId: String) {
        runAction("Stopped") {
            supervisor.stopProject(projectId)
            if (_state.value.selectedProject?.id == projectId) {
                refreshLogs()
            }
        }
    }

    fun stopSlot(slot: Int) {
        runAction("Worker stopped") {
            supervisor.stopSlot(slot)
        }
    }

    fun renameProject(projectId: String, newTitle: String) {
        runAction("Renamed project") {
            repository.renameProject(projectId, newTitle)
        }
    }

    fun deleteProject(project: ProjectRecord, onDeleted: () -> Unit = {}) {
        runAction("Deleted ${project.title}") {
            supervisor.stopProject(project.id)
            repository.deleteProject(project)
            if (_state.value.selectedProjectId == project.id) {
                _state.update { it.copy(selectedProjectId = null) }
            }
            onDeleted()
        }
    }

    fun openFile(relativePath: String) {
        val project = _state.value.selectedProject ?: return
        viewModelScope.launch {
            runCatching { repository.readFile(project, relativePath) }
                .onSuccess { text ->
                    _state.update { it.copy(editingPath = relativePath, editingContent = text) }
                }
                .onFailure { e ->
                    _state.update { it.copy(error = e.message ?: "Could not open file") }
                }
        }
    }

    fun closeFileEditor() {
        _state.update { it.copy(editingPath = null, editingContent = "") }
    }

    fun updateEditingContent(content: String) {
        _state.update { it.copy(editingContent = content) }
    }

    fun saveFile(relativePath: String, content: String) {
        val projectId = _state.value.selectedProjectId ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { repository.writeFile(projectId, relativePath, content) }
                .onSuccess { (updated, warning) ->
                    val files = repository.listFiles(updated)
                    _state.update {
                        it.copy(
                            busy = false,
                            files = files,
                            editingPath = null,
                            editingContent = "",
                            message = if (warning == null) "Saved $relativePath" else "Saved ($warning)"
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, error = e.message ?: "Failed to save file") }
                }
        }
    }

    fun createNewFile(relativePath: String) {
        val projectId = _state.value.selectedProjectId ?: return
        viewModelScope.launch {
            runCatching { repository.writeFile(projectId, relativePath, "") }
                .onSuccess { (updated, _) ->
                    val files = repository.listFiles(updated)
                    _state.update {
                        it.copy(
                            files = files,
                            editingPath = relativePath,
                            editingContent = "",
                            message = "Created $relativePath"
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(error = e.message ?: "Invalid file name") }
                }
        }
    }

    fun deleteFile(relativePath: String) {
        val projectId = _state.value.selectedProjectId ?: return
        runAction("Deleted $relativePath") {
            val updated = repository.deleteFile(projectId, relativePath)
            val files = repository.listFiles(updated)
            _state.update { it.copy(files = files) }
        }
    }

    fun updateEnvDraft(text: String) {
        _state.update { it.copy(envDraft = text, envError = null) }
    }

    fun saveEnv() {
        val projectId = _state.value.selectedProjectId ?: return
        val draft = _state.value.envDraft
        viewModelScope.launch {
            _state.update { it.copy(busy = true, envError = null) }
            runCatching { repository.saveEnvironment(projectId, draft) }
                .onSuccess {
                    _state.update { it.copy(busy = false, message = "Environment saved") }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, envError = e.message ?: "Invalid env format") }
                }
        }
    }

    fun updateSqlQuery(sql: String) {
        _state.update { it.copy(sqlQuery = sql) }
    }

    fun runSqlMode(mode: String) {
        val project = _state.value.selectedProject ?: return
        val sql = _state.value.sqlQuery
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { repository.runSql(project, mode, sql) }
                .onSuccess { output ->
                    _state.update { it.copy(busy = false, sqlResult = output) }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, sqlResult = "Error: ${e.message}") }
                }
        }
    }

    fun importCsv(uri: Uri) {
        val project = _state.value.selectedProject ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { repository.importCsv(project, uri) }
                .onSuccess { output ->
                    _state.update { it.copy(busy = false, sqlResult = output, message = output) }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, sqlResult = "Error: ${e.message}") }
                }
        }
    }

    fun exportCsv(uri: Uri) {
        val project = _state.value.selectedProject ?: return
        val sql = _state.value.sqlQuery
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            runCatching { repository.exportCsv(project, sql, uri) }
                .onSuccess { output ->
                    _state.update { it.copy(busy = false, sqlResult = output, message = "CSV exported") }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, sqlResult = "Error: ${e.message}") }
                }
        }
    }

    fun exportAllData(uri: Uri) {
        val project = _state.value.selectedProject ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, sqlResult = "Exporting all tables and rows...") }
            runCatching { repository.exportAllData(project, uri) }
                .onSuccess { output ->
                    _state.update { it.copy(busy = false, sqlResult = "$output\nSaved as ZIP (schema.sql, dump.sql, tables/*.csv, manifest.json).", message = output) }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, sqlResult = "Error: ${e.message}", error = e.message ?: "Export failed") }
                }
        }
    }
    fun setBindLan(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.setBindLan(enabled)
        }
    }

    fun setSessionMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsStore.setSessionMinutes(minutes)
        }
    }

    private suspend fun refreshProjectDetails(project: ProjectRecord) {
        val files = repository.listFiles(project)
        val logs = repository.readLogs(project)
        _state.update {
            it.copy(files = files, logs = logs)
        }
    }

    private fun runAction(successMessage: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            runCatching { block() }
                .onSuccess {
                    _state.update { it.copy(busy = false, message = successMessage) }
                }
                .onFailure { e ->
                    _state.update { it.copy(busy = false, error = e.message ?: "Operation failed") }
                }
        }
    }
}
