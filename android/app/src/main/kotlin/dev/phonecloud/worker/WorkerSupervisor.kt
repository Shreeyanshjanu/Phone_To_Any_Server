package dev.phonecloud.worker

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import dev.phonecloud.Worker0
import dev.phonecloud.Worker1
import dev.phonecloud.Worker2
import dev.phonecloud.data.MAX_WORKERS
import dev.phonecloud.data.ProjectKind
import dev.phonecloud.data.ProjectRecord
import dev.phonecloud.data.ProjectRepository
import dev.phonecloud.data.RunState
import dev.phonecloud.data.WorkerSlotState
import dev.phonecloud.data.formatServerUrls
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

class WorkerSupervisor(
    private val context: Context,
    private val repository: ProjectRepository,
    baseClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val healthClient = baseClient.newBuilder()
        .connectTimeout(700, TimeUnit.MILLISECONDS)
        .readTimeout(700, TimeUnit.MILLISECONDS)
        .callTimeout(1000, TimeUnit.MILLISECONDS)
        .build()

    private val _slots = MutableStateFlow(List(MAX_WORKERS) { WorkerSlotState(slot = it) })
    val slots: StateFlow<List<WorkerSlotState>> = _slots.asStateFlow()

    private var pollJob: Job? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            scope.launch {
                reconcileOnce()
                ensurePollingIfNeeded()
            }
        }
    }

    init {
        registerReceiver()
        scope.launch {
            reconcileOnce()
            ensurePollingIfNeeded()
        }
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(WorkerStateStore.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        receiverRegistered = true
    }

    suspend fun startProject(
        project: ProjectRecord,
        host: String,
        sessionMinutes: Int
    ): Int = withContext(Dispatchers.IO) {
        reconcileOnce()
        val existing = _slots.value.firstOrNull { it.projectId == project.id && it.isActive }
        if (existing != null) return@withContext existing.slot

        val envJson = repository.validatedEnvJson(project)
        val freeSlot = _slots.value.firstOrNull { !it.isActive }?.slot
            ?: throw IllegalStateException("All $MAX_WORKERS worker slots are running. Stop one first.")

        val folder = repository.projectDir(project)
        folder.mkdirs()
        File(folder, "port").delete()

        val initialState = WorkerSlotState(
            slot = freeSlot,
            projectId = project.id,
            title = project.title,
            kind = project.projectKind,
            state = RunState.STARTING,
            host = host,
            port = 0,
            startedAtMs = System.currentTimeMillis(),
            deadlineMs = System.currentTimeMillis() + sessionMinutes * 60_000L
        )
        WorkerStateStore.write(context, initialState)
        repository.updateRunStatus(project.id, RunState.STARTING)

        val intent = Intent(context, serviceClass(freeSlot)).apply {
            action = WorkerStateStore.ACTION_START
            putExtra(WorkerStateStore.EXTRA_SLOT, freeSlot)
            putExtra(WorkerStateStore.EXTRA_PROJECT_ID, project.id)
            putExtra(WorkerStateStore.EXTRA_TITLE, project.title)
            putExtra(WorkerStateStore.EXTRA_KIND, project.kind)
            putExtra(WorkerStateStore.EXTRA_ENTRY, project.entry)
            putExtra(WorkerStateStore.EXTRA_FOLDER, folder.absolutePath)
            putExtra(WorkerStateStore.EXTRA_HOST, host)
            putExtra(WorkerStateStore.EXTRA_ENV_JSON, envJson)
            putExtra(WorkerStateStore.EXTRA_SESSION_MINUTES, sessionMinutes)
        }
        ContextCompat.startForegroundService(context, intent)
        reconcileOnce()
        ensurePollingIfNeeded()
        freeSlot
    }

    suspend fun stopSlot(slot: Int) = withContext(Dispatchers.IO) {
        val current = _slots.value.getOrNull(slot) ?: return@withContext
        val intent = Intent(context, serviceClass(slot)).apply {
            action = WorkerStateStore.ACTION_STOP
        }
        runCatching { context.startService(intent) }
        current.projectId?.let { repository.updateRunStatus(it, RunState.STOPPED) }
        // Optimistically wait briefly for the worker to publish STOPPED.
        repeat(6) {
            delay(150L)
            reconcileOnce()
            if (_slots.value.getOrNull(slot)?.isActive != true) return@withContext
        }
        WorkerStateStore.clearStopped(context, slot)
        reconcileOnce()
    }

    suspend fun stopProject(projectId: String) {
        val matching = _slots.value.filter { it.projectId == projectId && it.isActive }
        for (slot in matching) {
            stopSlot(slot.slot)
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        reconcileOnce()
        ensurePollingIfNeeded()
    }

    private fun ensurePollingIfNeeded() {
        val hasActive = _slots.value.any { it.isActive }
        if (hasActive && pollJob?.isActive != true) {
            pollJob = scope.launch {
                while (isActive) {
                    delay(1000L)
                    reconcileOnce()
                    if (_slots.value.none { it.isActive }) break
                }
            }
        }
    }

    private suspend fun reconcileOnce() {
        val lanIp = findLanIpv4()
        val alivePids = runningAppPids()
        val previous = _slots.value
        val updated = (0 until MAX_WORKERS).map { slot ->
            var state = WorkerStateStore.read(context, slot)
            val graceActive = (System.currentTimeMillis() - state.startedAtMs) < 5_000L

            if (state.isActive && state.pid > 0 && state.pid !in alivePids && !graceActive) {
                state = state.copy(
                    state = RunState.STOPPED,
                    port = 0,
                    pid = 0,
                    error = state.error ?: "Worker process exited"
                )
                WorkerStateStore.write(context, state)
            }

            if (state.isActive && state.kind != ProjectKind.PYTHON && state.port > 0) {
                val healthy = probeHealth(state.port)
                if (healthy && state.state == RunState.STARTING) {
                    state = state.copy(state = RunState.RUNNING)
                    WorkerStateStore.write(context, state)
                }
            }

            val (localUrl, lanUrl) = if (state.isActive && state.kind != ProjectKind.PYTHON) {
                formatServerUrls(state.host, state.port, lanIp)
            } else {
                null to null
            }
            val finalSlot = state.copy(localUrl = localUrl, lanUrl = lanUrl)

            val prev = previous.getOrNull(slot)
            if (prev != null && prev.state != finalSlot.state && finalSlot.projectId != null) {
                repository.updateRunStatus(finalSlot.projectId, finalSlot.state)
            }
            finalSlot
        }
        _slots.value = updated
    }

    private fun probeHealth(port: Int): Boolean = runCatching {
        val request = Request.Builder()
            .url("http://127.0.0.1:$port/_phone/health")
            .get()
            .build()
        healthClient.newCall(request).execute().use { resp ->
            resp.isSuccessful
        }
    }.getOrDefault(false)

    private fun runningAppPids(): Set<Int> = runCatching {
        val am = context.getSystemService(ActivityManager::class.java) ?: return emptySet()
        am.runningAppProcesses
            ?.filter { it.processName.startsWith(context.packageName) }
            ?.map { it.pid }
            ?.toSet()
            ?: emptySet()
    }.getOrDefault(emptySet())

    private fun findLanIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
            for (addr in iface.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    return addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()

    private fun serviceClass(slot: Int): Class<*> = when (slot) {
        0 -> Worker0::class.java
        1 -> Worker1::class.java
        2 -> Worker2::class.java
        else -> error("Invalid worker slot: $slot")
    }
}
