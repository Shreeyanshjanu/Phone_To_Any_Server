package dev.phonecloud.worker

import android.content.Context
import android.content.Intent
import dev.phonecloud.data.MAX_WORKERS
import dev.phonecloud.data.RunState
import dev.phonecloud.data.WorkerSlotState
import java.io.File

object WorkerStateStore {
    const val ACTION_START = "dev.phonecloud.action.START_WORKER"
    const val ACTION_STOP = "dev.phonecloud.action.STOP_WORKER"
    const val ACTION_STATE_CHANGED = "dev.phonecloud.action.WORKER_STATE_CHANGED"

    const val EXTRA_SLOT = "slot"
    const val EXTRA_PROJECT_ID = "project_id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_KIND = "kind"
    const val EXTRA_ENTRY = "entry"
    const val EXTRA_FOLDER = "folder"
    const val EXTRA_HOST = "host"
    const val EXTRA_ENV_JSON = "env_json"
    const val EXTRA_SESSION_MINUTES = "session_minutes"

    private fun dir(context: Context): File = File(context.filesDir, "workers").apply { mkdirs() }

    private fun file(context: Context, slot: Int): File = File(dir(context), "slot_$slot.json")

    @Synchronized
    fun read(context: Context, slot: Int): WorkerSlotState {
        val target = file(context, slot)
        if (!target.isFile) return WorkerSlotState(slot = slot)
        val raw = runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
            ?: return WorkerSlotState(slot = slot)
        return WorkerSlotState.fromJson(slot, raw)
    }

    @Synchronized
    fun write(context: Context, state: WorkerSlotState) {
        val target = file(context, state.slot)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(state.toJson(), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(state.toJson(), Charsets.UTF_8)
            tmp.delete()
        }
        val intent = Intent(ACTION_STATE_CHANGED).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_SLOT, state.slot)
        }
        context.sendBroadcast(intent)
    }

    fun readAll(context: Context): List<WorkerSlotState> =
        (0 until MAX_WORKERS).map { slot -> read(context, slot) }

    fun clearStopped(context: Context, slot: Int) {
        write(context, WorkerSlotState(slot = slot, state = RunState.STOPPED))
    }
}
