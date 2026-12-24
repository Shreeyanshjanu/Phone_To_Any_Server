package dev.phonecloud.data

import android.content.Context
import com.chaquo.python.PyException
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Main-process Chaquopy gateway for static project inspection, archive import,
 * environment validation, and bounded SQLite console operations.
 * Never imports user Python modules.
 */
class PythonBridge(private val context: Context) {
    private val mutex = Mutex()

    private fun ensurePython(): Python {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context.applicationContext))
        }
        return Python.getInstance()
    }

    suspend fun inspectProject(srcFolderPath: String): Pair<ProjectKind, String> = runPy {
        val raw = ensurePython()
            .getModule("projects")
            .callAttr("inspect_project", srcFolderPath)
            .toString()
        parseInspectionResult(raw)
    }

    suspend fun importFile(
        sourceFilePath: String,
        extension: String,
        destSrcFolderPath: String
    ): Pair<ProjectKind, String> = runPy {
        val raw = ensurePython()
            .getModule("projects")
            .callAttr("import_file", sourceFilePath, extension.lowercase(), destSrcFolderPath)
            .toString()
        parseInspectionResult(raw)
    }

    suspend fun validateEnvironment(envText: String): String = runPy {
        ensurePython()
            .getModule("projects")
            .callAttr("environment", envText)
            .toString()
    }

    suspend fun databaseConsole(
        projectFolderPath: String,
        mode: String,
        sqlText: String = ""
    ): String = runPy {
        ensurePython()
            .getModule("database")
            .callAttr("console", projectFolderPath, mode, sqlText)
            .toString()
    }

    private suspend fun <T> runPy(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                block()
            } catch (e: PyException) {
                val message = e.message?.lineSequence()?.lastOrNull { it.isNotBlank() }
                    ?: "Python error"
                throw IllegalStateException(message, e)
            }
        }
    }
}
