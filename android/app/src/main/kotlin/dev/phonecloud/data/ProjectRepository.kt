package dev.phonecloud.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.UUID

class ProjectRepository(
    private val context: Context,
    private val dao: ProjectDao,
    private val python: PythonBridge
) {
    private val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    private val _projects = MutableStateFlow<List<ProjectRecord>>(emptyList())
    val projects: StateFlow<List<ProjectRecord>> = _projects.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _projects.value = dao.listAll()
    }

    suspend fun getProject(id: String): ProjectRecord? = withContext(Dispatchers.IO) {
        dao.findById(id)
    }

    fun projectDir(project: ProjectRecord): File = File(projectsRoot, project.folderName)

    fun sourceDir(project: ProjectRecord): File = File(projectDir(project), "src")

    fun logFile(project: ProjectRecord): File = File(projectDir(project), "server.log")

    fun portFile(project: ProjectRecord): File = File(projectDir(project), "port")

    suspend fun createFromTemplate(template: ProjectTemplate, customTitle: String? = null): ProjectRecord =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val folderName = "p_${id.replace("-", "").take(12)}"
            val root = File(projectsRoot, folderName).apply { mkdirs() }
            val src = File(root, "src").apply { mkdirs() }

            copyAssetTree(template.assetDir, src)

            val (kind, entry) = try {
                python.inspectProject(src.absolutePath)
            } catch (e: Exception) {
                root.deleteRecursively()
                throw e
            }

            if (template.defaultEnv.isNotBlank()) {
                python.validateEnvironment(template.defaultEnv)
            }

            val now = System.currentTimeMillis()
            val title = customTitle?.trim()?.takeIf { it.isNotEmpty() } ?: template.title
            val record = ProjectRecord(
                id = id,
                title = title,
                kind = kind.wireName,
                entry = entry,
                envText = template.defaultEnv,
                folderName = folderName,
                createdAtMs = now,
                updatedAtMs = now
            )
            dao.upsert(record)
            _projects.value = dao.listAll()
            record
        }

    suspend fun importFromUri(uri: Uri): ProjectRecord = withContext(Dispatchers.IO) {
        val displayName = queryDisplayName(uri) ?: "imported.py"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        require(ext in setOf("zip", "py", "html")) {
            "Select a .zip, .py, or .html file"
        }

        val id = UUID.randomUUID().toString()
        val folderName = "p_${id.replace("-", "").take(12)}"
        val root = File(projectsRoot, folderName).apply { mkdirs() }
        val destSrc = File(root, "src")
        val tempFile = File.createTempFile("import_", ".$ext", context.cacheDir)

        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                copyBounded(input, tempFile, maxBytes = 24L * 1024L * 1024L)
            } ?: throw IllegalStateException("Could not open selected file")

            val (kind, entry) = python.importFile(
                sourceFilePath = tempFile.absolutePath,
                extension = ext,
                destSrcFolderPath = destSrc.absolutePath
            )
            val now = System.currentTimeMillis()
            val baseName = displayName.substringBeforeLast('.').trim().ifEmpty { "Imported project" }
            val record = ProjectRecord(
                id = id,
                title = baseName.take(60),
                kind = kind.wireName,
                entry = entry,
                envText = "",
                folderName = folderName,
                createdAtMs = now,
                updatedAtMs = now
            )
            dao.upsert(record)
            _projects.value = dao.listAll()
            record
        } catch (e: Exception) {
            root.deleteRecursively()
            throw e
        } finally {
            tempFile.delete()
        }
    }

    suspend fun renameProject(projectId: String, newTitle: String): ProjectRecord =
        withContext(Dispatchers.IO) {
            val cleaned = newTitle.trim().take(60)
            require(cleaned.isNotEmpty()) { "Title cannot be empty" }
            val current = dao.findById(projectId) ?: error("Project not found")
            val updated = current.copy(title = cleaned, updatedAtMs = System.currentTimeMillis())
            dao.update(updated)
            _projects.value = dao.listAll()
            updated
        }

    suspend fun saveEnvironment(projectId: String, envText: String): ProjectRecord =
        withContext(Dispatchers.IO) {
            python.validateEnvironment(envText)
            val current = dao.findById(projectId) ?: error("Project not found")
            val updated = current.copy(envText = envText, updatedAtMs = System.currentTimeMillis())
            dao.update(updated)
            _projects.value = dao.listAll()
            updated
        }

    suspend fun validatedEnvJson(project: ProjectRecord): String =
        python.validateEnvironment(project.envText)

    suspend fun updateRunStatus(projectId: String, status: RunState) = withContext(Dispatchers.IO) {
        dao.updateRunStatus(projectId, System.currentTimeMillis(), status.wireName)
        _projects.value = dao.listAll()
    }

    suspend fun listFiles(project: ProjectRecord): List<ProjectFileEntry> =
        withContext(Dispatchers.IO) {
            val src = sourceDir(project)
            if (!src.exists()) return@withContext emptyList()
            src.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".pyc") && it.parentFile?.name != "__pycache__" }
                .map { file ->
                    val rel = file.relativeTo(src).path.replace('\\', '/')
                    ProjectFileEntry(rel, file.length())
                }
                .sortedBy { it.relativePath.lowercase() }
                .toList()
        }

    suspend fun readFile(project: ProjectRecord, relativePath: String): String =
        withContext(Dispatchers.IO) {
            val file = resolveSafeSourceFile(project, relativePath)
            require(file.isFile) { "File not found: $relativePath" }
            require(file.length() <= 512L * 1024L) { "File exceeds 512 KiB editor limit" }
            file.readText(Charsets.UTF_8)
        }

    suspend fun writeFile(
        projectId: String,
        relativePath: String,
        content: String
    ): Pair<ProjectRecord, String?> = withContext(Dispatchers.IO) {
        val current = dao.findById(projectId) ?: error("Project not found")
        val file = resolveSafeSourceFile(current, relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content, Charsets.UTF_8)

        var inspectWarning: String? = null
        val updated = try {
            val (kind, entry) = python.inspectProject(sourceDir(current).absolutePath)
            current.copy(
                kind = kind.wireName,
                entry = entry,
                updatedAtMs = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            inspectWarning = e.message
            current.copy(updatedAtMs = System.currentTimeMillis())
        }
        dao.update(updated)
        _projects.value = dao.listAll()
        updated to inspectWarning
    }

    suspend fun deleteFile(projectId: String, relativePath: String): ProjectRecord =
        withContext(Dispatchers.IO) {
            val current = dao.findById(projectId) ?: error("Project not found")
            val file = resolveSafeSourceFile(current, relativePath)
            if (file.exists()) {
                file.delete()
            }
            val updated = try {
                val (kind, entry) = python.inspectProject(sourceDir(current).absolutePath)
                current.copy(
                    kind = kind.wireName,
                    entry = entry,
                    updatedAtMs = System.currentTimeMillis()
                )
            } catch (_: Exception) {
                current.copy(updatedAtMs = System.currentTimeMillis())
            }
            dao.update(updated)
            _projects.value = dao.listAll()
            updated
        }

    suspend fun readLogs(project: ProjectRecord, maxBytes: Int = 64 * 1024): String =
        withContext(Dispatchers.IO) {
            val root = projectDir(project)
            val current = File(root, "server.log")
            val previous = File(root, "server.old")
            val sb = StringBuilder()
            if (previous.isFile) {
                sb.append(readTail(previous, maxBytes / 4))
                if (sb.isNotEmpty()) sb.append('\n')
            }
            if (current.isFile) {
                sb.append(readTail(current, maxBytes))
            }
            sb.toString().trim()
        }

    suspend fun clearLogs(project: ProjectRecord) = withContext(Dispatchers.IO) {
        val root = projectDir(project)
        File(root, "server.log").delete()
        File(root, "server.old").delete()
    }

    suspend fun runSql(project: ProjectRecord, mode: String, sqlText: String = ""): String =
        python.databaseConsole(projectDir(project).absolutePath, mode, sqlText)

    suspend fun importCsv(project: ProjectRecord, uri: Uri): String = withContext(Dispatchers.IO) {
        val inputCsv = File(projectDir(project), "input.csv")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                copyBounded(input, inputCsv, maxBytes = 8L * 1024L * 1024L)
            } ?: throw IllegalStateException("Could not open CSV file")
            python.databaseConsole(projectDir(project).absolutePath, "import")
        } finally {
            inputCsv.delete()
        }
    }

    suspend fun exportCsv(project: ProjectRecord, sql: String, destinationUri: Uri): String =
        withContext(Dispatchers.IO) {
            val resultCsv = File(projectDir(project), "result.csv")
            try {
                val message = python.databaseConsole(projectDir(project).absolutePath, "export", sql)
                require(resultCsv.isFile) { "Export did not produce result.csv" }
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    resultCsv.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Could not write destination CSV")
                message
            } finally {
                resultCsv.delete()
            }
        }

    suspend fun exportAllData(project: ProjectRecord, destinationUri: Uri): String =
        withContext(Dispatchers.IO) {
            val zip = File(projectDir(project), "export.zip")
            try {
                val message = python.databaseConsole(projectDir(project).absolutePath, "export_all")
                require(zip.isFile) { "Export did not produce a ZIP" }
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    zip.inputStream().use { input -> input.copyTo(out) }
                } ?: throw IllegalStateException("Could not write destination file")
                message
            } finally {
                zip.delete()
            }
        }
    suspend fun deleteProject(project: ProjectRecord) = withContext(Dispatchers.IO) {
        dao.deleteById(project.id)
        projectDir(project).deleteRecursively()
        _projects.value = dao.listAll()
    }

    private fun resolveSafeSourceFile(project: ProjectRecord, relativePath: String): File {
        val clean = sanitizeRelativePath(relativePath)
        val srcRoot = sourceDir(project).canonicalFile
        val target = File(srcRoot, clean).canonicalFile
        require(target.path.startsWith(srcRoot.path + File.separator)) {
            "Path escapes project folder"
        }
        return target
    }

    private fun copyAssetTree(assetPath: String, targetDir: File) {
        val children = context.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            targetDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                targetDir.outputStream().use { out -> input.copyTo(out) }
            }
            return
        }
        targetDir.mkdirs()
        for (child in children) {
            copyAssetTree("$assetPath/$child", File(targetDir, child))
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun copyBounded(input: InputStream, dest: File, maxBytes: Long) {
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        dest.outputStream().use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException("File exceeds ${maxBytes / (1024 * 1024)} MiB limit")
                }
                out.write(buffer, 0, read)
            }
        }
    }

    private fun readTail(file: File, maxBytes: Int): String {
        val len = file.length()
        if (len <= 0L) return ""
        val skip = (len - maxBytes).coerceAtLeast(0L)
        return file.inputStream().use { input ->
            if (skip > 0L) {
                var remaining = skip
                while (remaining > 0L) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0L) break
                    remaining -= skipped
                }
            }
            input.readBytes().toString(Charsets.UTF_8)
        }
    }
}
