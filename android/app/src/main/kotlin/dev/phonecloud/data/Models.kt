package dev.phonecloud.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONObject

const val MAX_WORKERS = 3

enum class ProjectKind(val wireName: String, val label: String) {
    FAST_API("FastAPI", "FastAPI"),
    STATIC("Static", "Static Site"),
    PYTHON("Python", "Python Script");

    companion object {
        fun fromWire(value: String): ProjectKind = when (value) {
            "FastAPI" -> FAST_API
            "Static" -> STATIC
            else -> PYTHON
        }
    }
}

enum class RunState(val wireName: String, val label: String) {
    STOPPED("STOPPED", "Stopped"),
    STARTING("STARTING", "Starting"),
    RUNNING("RUNNING", "Running"),
    ERROR("ERROR", "Error");

    companion object {
        fun fromWire(value: String): RunState =
            entries.firstOrNull { it.wireName == value } ?: STOPPED
    }
}

enum class ProjectTemplate(
    val id: String,
    val title: String,
    val description: String,
    val assetDir: String,
    val kind: ProjectKind,
    val entry: String,
    val defaultEnv: String = ""
) {
    API(
        id = "api",
        title = "Pocket Notes API",
        description = "FastAPI + SQLite CRUD service with interactive /docs.",
        assetDir = "api",
        kind = ProjectKind.FAST_API,
        entry = "main.py:app",
        defaultEnv = "APP_MESSAGE=Hello from your phone!"
    ),
    PORTAL(
        id = "portal",
        title = "Auth & Data Portal",
        description = "Login website + dynamic SQLite tables with zero hardcoded schema.",
        assetDir = "portal",
        kind = ProjectKind.FAST_API,
        entry = "main.py:app"
    ),
    SITE(
        id = "site",
        title = "Static Website",
        description = "Responsive HTML landing page served over HTTP.",
        assetDir = "site",
        kind = ProjectKind.STATIC,
        entry = "index.html"
    ),
    SCRIPT(
        id = "script",
        title = "Python Script",
        description = "Background Python 3.13 task with live log output.",
        assetDir = "script",
        kind = ProjectKind.PYTHON,
        entry = "main.py"
    )
}

@Entity(tableName = "projects")
data class ProjectRecord(
    @PrimaryKey val id: String,
    val title: String,
    val kind: String,
    val entry: String,
    val envText: String,
    val folderName: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val lastRunAtMs: Long? = null,
    val lastStatus: String = RunState.STOPPED.wireName
) {
    val projectKind: ProjectKind get() = ProjectKind.fromWire(kind)
}

data class AppSettings(
    val bindLan: Boolean = false,
    val sessionMinutes: Int = 30
) {
    val bindHost: String get() = if (bindLan) "0.0.0.0" else "127.0.0.1"
}

data class WorkerSlotState(
    val slot: Int,
    val projectId: String? = null,
    val title: String? = null,
    val kind: ProjectKind? = null,
    val state: RunState = RunState.STOPPED,
    val host: String = "127.0.0.1",
    val port: Int = 0,
    val pid: Int = 0,
    val startedAtMs: Long = 0L,
    val deadlineMs: Long = 0L,
    val error: String? = null,
    val localUrl: String? = null,
    val lanUrl: String? = null
) {
    val isActive: Boolean get() = state == RunState.STARTING || state == RunState.RUNNING

    fun toJson(): String = JSONObject().apply {
        put("slot", slot)
        put("projectId", projectId ?: JSONObject.NULL)
        put("title", title ?: JSONObject.NULL)
        put("kind", kind?.wireName ?: JSONObject.NULL)
        put("state", state.wireName)
        put("host", host)
        put("port", port)
        put("pid", pid)
        put("startedAtMs", startedAtMs)
        put("deadlineMs", deadlineMs)
        put("error", error ?: JSONObject.NULL)
    }.toString()

    companion object {
        fun fromJson(slot: Int, raw: String): WorkerSlotState = runCatching {
            val obj = JSONObject(raw)
            WorkerSlotState(
                slot = slot,
                projectId = obj.optStringOrNull("projectId"),
                title = obj.optStringOrNull("title"),
                kind = obj.optStringOrNull("kind")?.let(ProjectKind::fromWire),
                state = RunState.fromWire(obj.optString("state", RunState.STOPPED.wireName)),
                host = obj.optString("host", "127.0.0.1"),
                port = obj.optInt("port", 0),
                pid = obj.optInt("pid", 0),
                startedAtMs = obj.optLong("startedAtMs", 0L),
                deadlineMs = obj.optLong("deadlineMs", 0L),
                error = obj.optStringOrNull("error")
            )
        }.getOrElse { WorkerSlotState(slot = slot) }

        private fun JSONObject.optStringOrNull(key: String): String? {
            if (!has(key) || isNull(key)) return null
            return optString(key).takeIf { it.isNotEmpty() }
        }
    }
}

data class ProjectFileEntry(
    val relativePath: String,
    val sizeBytes: Long
)

internal fun parseInspectionResult(raw: String): Pair<ProjectKind, String> {
    val sep = raw.indexOf('|')
    require(sep > 0 && sep < raw.lastIndex) { "Unexpected project description: $raw" }
    val kind = ProjectKind.fromWire(raw.substring(0, sep))
    val entry = raw.substring(sep + 1)
    return kind to entry
}

internal fun sanitizeRelativePath(relativePath: String): String {
    val normalized = relativePath.replace('\\', '/').trim().trimStart('/')
    require(normalized.isNotEmpty()) { "File path cannot be empty" }
    require(!normalized.contains(':')) { "Invalid file path" }
    val parts = normalized.split('/')
    require(parts.none { it.isEmpty() || it == "." || it == ".." }) { "Invalid relative path" }
    return parts.joinToString("/")
}

fun formatDurationRemaining(deadlineMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val remainingSec = ((deadlineMs - nowMs) / 1000L).coerceAtLeast(0L)
    val hours = remainingSec / 3600L
    val minutes = (remainingSec % 3600L) / 60L
    val seconds = remainingSec % 60L
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatServerUrls(
    host: String,
    port: Int,
    lanIp: String?
): Pair<String?, String?> {
    if (port <= 0) return null to null
    val local = "http://127.0.0.1:$port"
    val lan = if (host == "0.0.0.0" && !lanIp.isNullOrBlank()) {
        "http://$lanIp:$port"
    } else {
        null
    }
    return local to lan
}
