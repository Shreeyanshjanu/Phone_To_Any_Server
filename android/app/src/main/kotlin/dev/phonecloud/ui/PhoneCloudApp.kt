package dev.phonecloud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.phonecloud.data.MAX_WORKERS
import dev.phonecloud.data.ProjectFileEntry
import dev.phonecloud.data.ProjectKind
import dev.phonecloud.data.ProjectRecord
import dev.phonecloud.data.ProjectTemplate
import dev.phonecloud.data.RunState
import dev.phonecloud.data.WorkerSlotState
import dev.phonecloud.data.formatDurationRemaining
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneCloudApp(
    viewModel: MainViewModel,
    onPickProjectFile: () -> Unit,
    onPickCsvImport: () -> Unit,
    onPickCsvExport: () -> Unit,
    onPickExportAll: () -> Unit,
    onRequestNotificationsIfNeeded: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showCreateSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.message, state.error) {
        val text = state.error ?: state.message
        if (!text.isNullOrBlank()) {
            snackbarHostState.showSnackbar(text)
            viewModel.clearFeedback()
        }
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }
    }
    val copyText: (String, String) -> Unit = { label, text ->
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                state = state,
                snackbarHostState = snackbarHostState,
                onRefresh = { viewModel.refreshAll() },
                onOpenSettings = { navController.navigate("settings") },
                onOpenCreate = { showCreateSheet = true },
                onOpenProject = { id ->
                    viewModel.openProject(id)
                    navController.navigate("detail")
                },
                onStartProject = { project ->
                    onRequestNotificationsIfNeeded()
                    viewModel.startProject(project)
                },
                onStopProject = { id -> viewModel.stopProject(id) },
                onStopSlot = { slot -> viewModel.stopSlot(slot) },
                onOpenUrl = openUrl,
                onCopyUrl = { url -> copyText("Server URL", url) }
            )
        }

        composable("detail") {
            val project = state.selectedProject
            if (project == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack("home", inclusive = false)
                }
            } else {
                val activeSlot = state.slots.firstOrNull { it.projectId == project.id && it.isActive }
                ProjectDetailScreen(
                    project = project,
                    slot = activeSlot,
                    state = state,
                    snackbarHostState = snackbarHostState,
                    onBack = {
                        viewModel.closeProject()
                        navController.popBackStack()
                    },
                    onStart = {
                        onRequestNotificationsIfNeeded()
                        viewModel.startProject(project)
                    },
                    onStop = { viewModel.stopProject(project.id) },
                    onRename = { newTitle -> viewModel.renameProject(project.id, newTitle) },
                    onDelete = {
                        viewModel.deleteProject(project) {
                            navController.popBackStack("home", inclusive = false)
                        }
                    },
                    onOpenUrl = openUrl,
                    onCopyUrl = { url -> copyText("Server URL", url) },
                    onRefreshLogs = { viewModel.refreshLogs() },
                    onClearLogs = { viewModel.clearLogs() },
                    onOpenFile = { path -> viewModel.openFile(path) },
                    onCreateFile = { path -> viewModel.createNewFile(path) },
                    onDeleteFile = { path -> viewModel.deleteFile(path) },
                    onCloseEditor = { viewModel.closeFileEditor() },
                    onEditContentChange = { text -> viewModel.updateEditingContent(text) },
                    onSaveFile = { path, text -> viewModel.saveFile(path, text) },
                    onSqlQueryChange = { sql -> viewModel.updateSqlQuery(sql) },
                    onRunSqlMode = { mode -> viewModel.runSqlMode(mode) },
                    onImportCsv = onPickCsvImport,
                    onExportCsv = onPickCsvExport,
                    onExportAll = onPickExportAll,
                    onEnvChange = { text -> viewModel.updateEnvDraft(text) },
                    onSaveEnv = { viewModel.saveEnv() }
                )
            }
        }

        composable("settings") {
            SettingsScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onToggleLan = { viewModel.setBindLan(it) },
                onSelectDuration = { viewModel.setSessionMinutes(it) }
            )
        }
    }

    if (showCreateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            containerColor = NavySurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("New project", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Start from a bundled template or import a .zip, .py, or .html file.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(16.dp))

                ProjectTemplate.entries.forEach { template ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clickable {
                                showCreateSheet = false
                                viewModel.createFromTemplate(template) { id ->
                                    viewModel.openProject(id)
                                    navController.navigate("detail")
                                }
                            },
                        colors = CardDefaults.cardColors(containerColor = NavySurfaceHigh),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                KindBadge(template.kind)
                                Spacer(Modifier.height(8.dp))
                                Text(template.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    template.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        showCreateSheet = false
                        onPickProjectFile()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import .zip, .py, or .html")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    state: UiState,
    snackbarHostState: SnackbarHostState,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCreate: () -> Unit,
    onOpenProject: (String) -> Unit,
    onStartProject: (ProjectRecord) -> Unit,
    onStopProject: (String) -> Unit,
    onStopSlot: (Int) -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit
) {
    val activeSlots = state.slots.filter { it.isActive }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activeSlots.isNotEmpty()) {
        while (activeSlots.isNotEmpty()) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Scaffold(
        containerColor = NavyBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyBg),
                title = {
                    Column {
                        Text("Phone to Any Server", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${activeSlots.size}/$MAX_WORKERS slots active · ${if (state.settings.bindLan) "LAN" else "Local"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenCreate,
                containerColor = CobaltPrimary,
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = "New project")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (activeSlots.isNotEmpty()) {
                    item {
                        Text(
                            "Running workers",
                            style = MaterialTheme.typography.labelMedium,
                            color = MintAccent
                        )
                    }
                    items(activeSlots, key = { "slot_${it.slot}" }) { slot ->
                        ActiveWorkerCard(
                            slot = slot,
                            nowMs = nowMs,
                            onStop = { onStopSlot(slot.slot) },
                            onOpenUrl = onOpenUrl,
                            onCopyUrl = onCopyUrl,
                            onTap = { slot.projectId?.let(onOpenProject) }
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Projects",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                if (state.projects.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = NavySurface),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Host right from your phone", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "Create a FastAPI service, static site, or Python 3.13 script in an isolated OS process.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(onClick = onOpenCreate) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Create project")
                                }
                            }
                        }
                    }
                } else {
                    items(state.projects, key = { it.id }) { project ->
                        val slot = state.slots.firstOrNull { it.projectId == project.id && it.isActive }
                        ProjectCard(
                            project = project,
                            activeSlot = slot,
                            onOpen = { onOpenProject(project.id) },
                            onStart = { onStartProject(project) },
                            onStop = { onStopProject(project.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveWorkerCard(
    slot: WorkerSlotState,
    nowMs: Long,
    onStop: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onTap: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap),
        colors = CardDefaults.cardColors(containerColor = NavySurfaceHigh),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(slot.state)
                Spacer(Modifier.width(8.dp))
                Text(
                    slot.title ?: "Worker ${slot.slot + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Slot ${slot.slot + 1} · ${formatDurationRemaining(slot.deadlineMs, nowMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MintAccent
                )
            }
            Spacer(Modifier.height(6.dp))
            val url = slot.lanUrl ?: slot.localUrl
            Text(
                when {
                    url != null -> url
                    slot.kind == ProjectKind.PYTHON -> "Running script (no HTTP port)"
                    else -> "Starting server…"
                },
                style = MonoStyle,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (url != null) {
                    FilledTonalButton(onClick = { onOpenUrl(url) }) {
                        Text("Open")
                    }
                    OutlinedButton(onClick = { onCopyUrl(url) }) {
                        Text("Copy")
                    }
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = onStop,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectRecord,
    activeSlot: WorkerSlotState?,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KindBadge(project.projectKind)
                    if (activeSlot != null) {
                        StatusDot(activeSlot.state)
                        Text(
                            activeSlot.state.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MintAccent
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    project.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    project.entry,
                    style = MonoStyle,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            if (activeSlot != null) {
                OutlinedButton(
                    onClick = onStop,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = RoseError)
                ) {
                    Text("Stop")
                }
            } else {
                Button(
                    onClick = onStart,
                    colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = Color.White)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Run")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectDetailScreen(
    project: ProjectRecord,
    slot: WorkerSlotState?,
    state: UiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit,
    onRefreshLogs: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenFile: (String) -> Unit,
    onCreateFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onCloseEditor: () -> Unit,
    onEditContentChange: (String) -> Unit,
    onSaveFile: (String, String) -> Unit,
    onSqlQueryChange: (String) -> Unit,
    onRunSqlMode: (String) -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onExportAll: () -> Unit,
    onEnvChange: (String) -> Unit,
    onSaveEnv: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    val tabs = listOf("Overview", "Files", "Logs", "Database", "Env")

    // Auto-refresh logs while Logs tab is open and worker is active.
    LaunchedEffect(selectedTab, slot?.isActive) {
        if (selectedTab == 2) {
            onRefreshLogs()
            while (slot?.isActive == true) {
                delay(1500L)
                onRefreshLogs()
            }
        }
    }

    Scaffold(
        containerColor = NavyBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyBg),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Text(
                        project.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Default.Edit, contentDescription = "Rename")
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = RoseError)
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            SecondaryScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = NavyBg,
                edgePadding = 12.dp
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) }
                    )
                }
            }

            when (selectedTab) {
                0 -> OverviewTab(
                    project = project,
                    slot = slot,
                    onStart = onStart,
                    onStop = onStop,
                    onOpenUrl = onOpenUrl,
                    onCopyUrl = onCopyUrl
                )
                1 -> FilesTab(
                    files = state.files,
                    onOpenFile = onOpenFile,
                    onDeleteFile = onDeleteFile,
                    onNewFile = { showNewFileDialog = true }
                )
                2 -> LogsTab(
                    logs = state.logs,
                    onRefresh = onRefreshLogs,
                    onClear = onClearLogs
                )
                3 -> DatabaseTab(
                    sql = state.sqlQuery,
                    result = state.sqlResult,
                    onSqlChange = onSqlQueryChange,
                    onRun = { onRunSqlMode("query") },
                    onSchema = { onRunSqlMode("schema") },
                    onBackup = { onRunSqlMode("backup") },
                    onRestore = { onRunSqlMode("restore") },
                    onImportCsv = onImportCsv,
                    onExportCsv = onExportCsv,
                    onExportAll = onExportAll
                )
                4 -> EnvTab(
                    envText = state.envDraft,
                    envError = state.envError,
                    onEnvChange = onEnvChange,
                    onSave = onSaveEnv
                )
            }
        }
    }

    if (state.editingPath != null) {
        val path = state.editingPath
        AlertDialog(
            onDismissRequest = onCloseEditor,
            containerColor = NavySurface,
            title = { Text(path, style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = state.editingContent,
                    onValueChange = onEditContentChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    textStyle = MonoStyle,
                    singleLine = false
                )
            },
            confirmButton = {
                Button(onClick = { onSaveFile(path, state.editingContent) }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = onCloseEditor) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRenameDialog) {
        var title by remember { mutableStateOf(project.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = NavySurface,
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    showRenameDialog = false
                    onRename(title)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = NavySurface,
            title = { Text("Delete project?") },
            text = { Text("This stops any running worker and permanently deletes \"${project.title}\", its logs, and its SQLite database.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color(0xFF2B060B))
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showNewFileDialog) {
        var filename by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = NavySurface,
            title = { Text("New file") },
            text = {
                OutlinedTextField(
                    value = filename,
                    onValueChange = { filename = it },
                    placeholder = { Text("e.g. helper.py or page.html") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (filename.isNotBlank()) {
                        showNewFileDialog = false
                        onCreateFile(filename.trim())
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun OverviewTab(
    project: ProjectRecord,
    slot: WorkerSlotState?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(slot?.isActive) {
        while (slot?.isActive == true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = NavySurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KindBadge(project.projectKind)
                    Spacer(Modifier.weight(1f))
                    StatusDot(slot?.state ?: RunState.STOPPED)
                    Text(
                        (slot?.state ?: RunState.STOPPED).label,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Text("Entrypoint: ${project.entry}", style = MonoStyle, color = TextSecondary)
                if (slot != null && slot.isActive) {
                    Text(
                        "Worker slot ${slot.slot + 1} · auto-stop in ${formatDurationRemaining(slot.deadlineMs, nowMs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MintAccent
                    )
                    Button(
                        onClick = onStop,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = Color(0xFF2B060B))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop worker")
                    }
                } else {
                    Button(
                        onClick = onStart,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = Color.White)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start worker")
                    }
                }
                if (slot?.error != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = RoseError, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(slot.error, color = RoseError, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (slot?.localUrl != null) {
            EndpointCard("Loopback URL", slot.localUrl, project.projectKind == ProjectKind.FAST_API, onOpenUrl, onCopyUrl)
        }
        if (slot?.lanUrl != null) {
            EndpointCard("Local Network URL", slot.lanUrl, project.projectKind == ProjectKind.FAST_API, onOpenUrl, onCopyUrl)
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = NavySurface),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Runtime guarantees", style = MaterialTheme.typography.titleMedium)
                Text(
                    "• Runs in an isolated Android OS process (:worker0–:worker2).\n" +
                        "• Bounded request rate (60 req/s) and 1 MiB body limit.\n" +
                        "• Private SQLite database via PHONE_DB env variable.\n" +
                        "• Secrets in APP_* variables are redacted from logs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun EndpointCard(
    label: String,
    url: String,
    showDocs: Boolean,
    onOpenUrl: (String) -> Unit,
    onCopyUrl: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = NavySurfaceHigh),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MintAccent)
            Text(url, style = MonoStyle)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { onOpenUrl(url) }) { Text("Open") }
                OutlinedButton(onClick = { onCopyUrl(url) }) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copy")
                }
                if (showDocs) {
                    OutlinedButton(onClick = { onOpenUrl("$url/docs") }) { Text("/docs") }
                }
            }
        }
    }
}

@Composable
private fun FilesTab(
    files: List<ProjectFileEntry>,
    onOpenFile: (String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onNewFile: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("${files.size} file(s)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onNewFile) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New file")
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files, key = { it.relativePath }) { entry ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFile(entry.relativePath) },
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.relativePath, style = MonoStyle)
                            Text("${entry.sizeBytes} bytes", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        }
                        IconButton(onClick = { onDeleteFile(entry.relativePath) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete file", tint = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogsTab(
    logs: String,
    onRefresh: () -> Unit,
    onClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = onRefresh) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Refresh")
            }
            OutlinedButton(onClick = onClear) { Text("Clear") }
        }
        Spacer(Modifier.height(10.dp))
        Surface(
            modifier = Modifier
                .fillMaxSize(),
            color = ConsoleBg,
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = logs.ifEmpty { "No logs yet. Start the worker to capture output." },
                style = MonoStyle,
                color = if (logs.isEmpty()) TextSecondary else MintAccent,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

@Composable
private fun DatabaseTab(
    sql: String,
    result: String,
    onSqlChange: (String) -> Unit,
    onRun: () -> Unit,
    onSchema: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onImportCsv: () -> Unit,
    onExportCsv: () -> Unit,
    onExportAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = sql,
            onValueChange = onSqlChange,
            label = { Text("Single SQLite statement") },
            textStyle = MonoStyle,
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onRun) { Text("Run SQL") }
            FilledTonalButton(onClick = onSchema) { Text("Schema") }
            OutlinedButton(onClick = onBackup) { Text("Backup") }
            OutlinedButton(onClick = onRestore) { Text("Restore") }
            OutlinedButton(onClick = onImportCsv) { Text("Import CSV") }
            OutlinedButton(onClick = onExportCsv) { Text("Export CSV") }
        }
        FilledTonalButton(onClick = onExportAll, modifier = Modifier.fillMaxWidth()) {
            Text("Export all data (ZIP): schemas + every row")
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            color = ConsoleBg,
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = result.ifEmpty { "Query results appear here (3s timeout, max 100 rows)." },
                style = MonoStyle,
                color = if (result.isEmpty()) TextSecondary else TextPrimary,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

@Composable
private fun EnvTab(
    envText: String,
    envError: String?,
    onEnvChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "One APP_NAME=value per line. Values are automatically masked in worker logs.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        OutlinedTextField(
            value = envText,
            onValueChange = onEnvChange,
            label = { Text("Environment variables") },
            placeholder = { Text("APP_MESSAGE=Hello\nAPP_API_KEY=secret") },
            textStyle = MonoStyle,
            isError = envError != null,
            supportingText = envError?.let { { Text(it) } },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text("Validate & Save")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(
    state: UiState,
    onBack: () -> Unit,
    onToggleLan: (Boolean) -> Unit,
    onSelectDuration: (Int) -> Unit
) {
    val durations = listOf(15, 30, 60, 120, 240)
    Scaffold(
        containerColor = NavyBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = NavyBg),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Allow local network access", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (state.settings.bindLan) {
                                "Binds to 0.0.0.0. Other devices on the same Wi-Fi can reach running servers."
                            } else {
                                "Binds to 127.0.0.1 (this phone only)."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (state.settings.bindLan) AmberWarn else TextSecondary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.settings.bindLan,
                        onCheckedChange = onToggleLan
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Session deadline", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Workers stop automatically when the timer expires to protect battery life.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        durations.forEach { mins ->
                            FilterChip(
                                selected = state.settings.sessionMinutes == mins,
                                onClick = { onSelectDuration(mins) },
                                label = { Text(if (mins < 60) "${mins}m" else "${mins / 60}h") }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = OutlineSubtle)
            Text(
                "Phone to Any Server v0.1.0 · Python 3.13 + FastAPI + Uvicorn · $MAX_WORKERS isolated worker slots.",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun KindBadge(kind: ProjectKind) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val (bg, fg) = when (kind) {
        ProjectKind.FAST_API -> if (dark) Color(0xFF1A3A7A) to Color(0xFF9EC0FF) else Color(0xFFDCE3FF) to Color(0xFF1E3FBF)
        ProjectKind.STATIC -> if (dark) Color(0xFF163D34) to MintAccent else Color(0xFFCDF5E3) to Color(0xFF0B6B49)
        ProjectKind.PYTHON -> if (dark) Color(0xFF3E3114) to AmberWarn else Color(0xFFFFF0CC) to Color(0xFF8A5A00)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(kind.label, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StatusDot(state: RunState) {
    val color = when (state) {
        RunState.RUNNING -> MintAccent
        RunState.STARTING -> AmberWarn
        RunState.ERROR -> RoseError
        RunState.STOPPED -> TextSecondary
    }
    Box(
        modifier = Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color)
    )
}
