package dev.phonecloud

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import com.chaquo.python.PyException
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import dev.phonecloud.data.ProjectKind
import dev.phonecloud.data.RunState
import dev.phonecloud.data.WorkerSlotState
import dev.phonecloud.data.formatDurationRemaining
import dev.phonecloud.worker.WorkerStateStore
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

abstract class BaseWorkerService(private val slot: Int) : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val shuttingDown = AtomicBoolean(false)
    private var deadlineTask: ScheduledFuture<*>? = null
    private var portWatcherTask: ScheduledFuture<*>? = null
    private var currentState = WorkerSlotState(slot = slot)
    private var currentFolder: File? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PhoneApp.ensureNotificationChannel(this)
        when (intent?.action) {
            WorkerStateStore.ACTION_STOP -> {
                shutdownNow(
                    finalState = RunState.STOPPED,
                    error = null,
                    killProcess = true
                )
                return START_NOT_STICKY
            }

            WorkerStateStore.ACTION_START -> {
                val projectId = intent.getStringExtra(WorkerStateStore.EXTRA_PROJECT_ID) ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val title = intent.getStringExtra(WorkerStateStore.EXTRA_TITLE) ?: "Server"
                val kindName = intent.getStringExtra(WorkerStateStore.EXTRA_KIND) ?: "Python"
                val kind = ProjectKind.fromWire(kindName)
                val entry = intent.getStringExtra(WorkerStateStore.EXTRA_ENTRY) ?: "main.py"
                val folderPath = intent.getStringExtra(WorkerStateStore.EXTRA_FOLDER) ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val host = intent.getStringExtra(WorkerStateStore.EXTRA_HOST) ?: "127.0.0.1"
                val envJson = intent.getStringExtra(WorkerStateStore.EXTRA_ENV_JSON) ?: "{}"
                val sessionMinutes = intent.getIntExtra(WorkerStateStore.EXTRA_SESSION_MINUTES, 30)
                    .coerceIn(5, 240)

                val now = System.currentTimeMillis()
                val deadline = now + sessionMinutes * 60_000L
                val folder = File(folderPath)
                currentFolder = folder
                File(folder, "port").delete()

                currentState = WorkerSlotState(
                    slot = slot,
                    projectId = projectId,
                    title = title,
                    kind = kind,
                    state = RunState.STARTING,
                    host = host,
                    port = 0,
                    pid = Process.myPid(),
                    startedAtMs = now,
                    deadlineMs = deadline
                )
                WorkerStateStore.write(this, currentState)
                promoteForeground(title, "Starting ${kind.label}…")

                startDeadlineTimer(sessionMinutes)
                startPortWatcher(folder, kind)
                launchPythonThread(folder, title, kind, entry, host, envJson)
                return START_NOT_STICKY
            }

            else -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }
    }

    private fun startDeadlineTimer(sessionMinutes: Int) {
        deadlineTask?.cancel(false)
        deadlineTask = scheduler.schedule({
            appendLog(currentFolder, "Session limit (${sessionMinutes}m) reached. Stopping.")
            shutdownNow(finalState = RunState.STOPPED, error = null, killProcess = true)
        }, sessionMinutes.toLong(), TimeUnit.MINUTES)
    }

    private fun startPortWatcher(folder: File, kind: ProjectKind) {
        portWatcherTask?.cancel(false)
        val portFile = File(folder, "port")
        portWatcherTask = scheduler.scheduleWithFixedDelay({
            if (shuttingDown.get()) return@scheduleWithFixedDelay
            if (portFile.isFile) {
                val parsed = runCatching { portFile.readText(Charsets.US_ASCII).trim().toInt() }.getOrNull()
                if (parsed != null && (parsed > 0 || kind == ProjectKind.PYTHON)) {
                    if (currentState.port != parsed || currentState.state == RunState.STARTING) {
                        val nextState = if (kind == ProjectKind.PYTHON) RunState.RUNNING else currentState.state
                        currentState = currentState.copy(port = parsed, state = nextState)
                        WorkerStateStore.write(this, currentState)
                        val detail = if (parsed > 0) {
                            "Port $parsed · ends in ${formatDurationRemaining(currentState.deadlineMs)}"
                        } else {
                            "Running script · ends in ${formatDurationRemaining(currentState.deadlineMs)}"
                        }
                        mainHandler.post {
                            if (!shuttingDown.get()) {
                                promoteForeground(currentState.title ?: "Server", detail)
                            }
                        }
                    }
                    portWatcherTask?.cancel(false)
                }
            }
        }, 150L, 250L, TimeUnit.MILLISECONDS)
    }

    private fun launchPythonThread(
        folder: File,
        title: String,
        kind: ProjectKind,
        entry: String,
        host: String,
        envJson: String
    ) {
        val thread = Thread({
            try {
                if (!Python.isStarted()) {
                    Python.start(AndroidPlatform(applicationContext))
                }
                val hosting = Python.getInstance().getModule("hosting")
                hosting.callAttr("launch", folder.absolutePath, title, kind.wireName, entry, host, envJson)
                if (!shuttingDown.get()) {
                    shutdownNow(finalState = RunState.STOPPED, error = null, killProcess = true)
                }
            } catch (e: PyException) {
                if (!shuttingDown.get()) {
                    val msg = e.message?.lineSequence()?.lastOrNull { it.isNotBlank() }
                        ?: "Python execution failed"
                    appendLog(folder, "Error: $msg")
                    shutdownNow(finalState = RunState.ERROR, error = msg, killProcess = true)
                }
            } catch (t: Throwable) {
                if (!shuttingDown.get()) {
                    val msg = t.message ?: t.javaClass.simpleName
                    appendLog(folder, "Error: $msg")
                    shutdownNow(finalState = RunState.ERROR, error = msg, killProcess = true)
                }
            }
        }, "worker-$slot-python")
        thread.isDaemon = true
        thread.start()
    }

    private fun shutdownNow(finalState: RunState, error: String?, killProcess: Boolean) {
        if (!shuttingDown.compareAndSet(false, true)) return
        deadlineTask?.cancel(true)
        portWatcherTask?.cancel(true)
        currentFolder?.let { File(it, "port").delete() }

        val updated = currentState.copy(
            state = finalState,
            port = 0,
            pid = 0,
            error = error
        )
        WorkerStateStore.write(this, updated)

        mainHandler.post {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            if (killProcess) {
                mainHandler.postDelayed({
                    Process.killProcess(Process.myPid())
                }, 150L)
            }
        }
    }

    private fun promoteForeground(title: String, content: String) {
        val notification = buildNotification(title, content)
        val notificationId = NOTIFICATION_BASE_ID + slot
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(notificationId, notification)
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            slot * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, javaClass).apply {
            action = WorkerStateStore.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            slot * 10 + 2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, PhoneApp.CHANNEL_WORKERS)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setSmallIcon(R.drawable.ic_cloud_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(Notification.Action.Builder(null, "Stop", stopPending).build())
            .build()
    }

    private fun appendLog(folder: File?, line: String) {
        if (folder == null) return
        runCatching {
            val timestamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date())
            File(folder, "server.log").appendText("$timestamp $line\n")
        }
    }

    override fun onDestroy() {
        deadlineTask?.cancel(true)
        portWatcherTask?.cancel(true)
        scheduler.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_BASE_ID = 4100
    }
}

class Worker0 : BaseWorkerService(slot = 0)
class Worker1 : BaseWorkerService(slot = 1)
class Worker2 : BaseWorkerService(slot = 2)
