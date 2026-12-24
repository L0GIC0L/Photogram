package com.l0gic0l.larder.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.l0gic0l.larder.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import kotlin.coroutines.coroutineContext

data class ModelOption(
    val id: String,
    val name: String,
    val blurb: String,
    val url: String,
    val fileName: String,
    val sizeBytes: Long,
    val recommended: Boolean = false,
)

object ModelCatalog {
    /** The model file the user picked, if any. Its name is kept in the settings. */
    val IMPORTED = ModelOption(
        id = "imported", name = "Your own model file", blurb = "A .litertlm file already on this phone.",
        url = "", fileName = "imported.litertlm", sizeBytes = 0,
    )

    val options = listOf(
        ModelOption(
            id = "gemma4-e2b",
            name = "Gemma 4 E2B",
            blurb = "Decodes receipt shorthand the catalogue does not know and answers questions about your stock. 2.6 GB download, about 3 GB of RAM while running.",
            // One fixed revision, not main: the file on main gets replaced by ones of another size.
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/6e5c4f1e395deb959c494953478fa5cec4b8008f/gemma-4-E2B-it.litertlm",
            fileName = "gemma-4-E2B-it.litertlm",
            sizeBytes = 2_588_147_712,
            recommended = true,
        ),
    )

    fun byId(id: String) = (options + IMPORTED).firstOrNull { it.id == id }
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val modelId: String, val downloaded: Long, val total: Long) : DownloadState
    data class Failed(val modelId: String, val reason: String) : DownloadState
    data class Done(val modelId: String) : DownloadState
}

sealed interface ImportState {
    data object Idle : ImportState
    /** [total] is 0 when the file's app doesn't say how large it is. */
    data class Copying(val done: Long, val total: Long) : ImportState
    data class Failed(val reason: String) : ImportState
}

/**
 * The model files on this phone. Downloads go through the system DownloadManager: it survives app
 * restarts, resumes, and shows its own notification.
 *
 * A model is written under another name and renamed once complete, so a file under its final name is whole.
 */
class ModelManager(private val context: Context, private val settings: SettingsStore, private val scope: CoroutineScope) {
    private val dm = context.getSystemService(DownloadManager::class.java)
    private val lock = Mutex()

    private val _installed = MutableStateFlow<List<ModelOption>>(emptyList())
    /** The models ready to use, as of the last [settle]. */
    val installed: StateFlow<List<ModelOption>> = _installed

    private val _importing = MutableStateFlow<ImportState>(ImportState.Idle)
    val importing: StateFlow<ImportState> = _importing
    private var importJob: Job? = null

    fun dir(): File = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }
    fun file(opt: ModelOption) = File(dir(), opt.fileName)
    private fun part(opt: ModelOption) = File(dir(), opt.fileName + ".part")

    /**
     * Goes by what the file is, not by its exact size: another revision of a model is as good. The
     * rough size check is for a download cut short by Larder 1.1.0 or older, which used the final name.
     */
    fun isInstalled(opt: ModelOption) = file(opt).let { it.length() >= opt.sizeBytes / 10 * 9 && it.isFile && it.inputStream().use(::isModel) }

    /** The model to use: the chosen one, or else any that is installed. */
    suspend fun chosen(): ModelOption? {
        settle()
        return ModelCatalog.byId(settings.current().modelId)?.takeIf { it in installed.value }
    }

    suspend fun start(opt: ModelOption) {
        part(opt).delete()
        val req = DownloadManager.Request(Uri.parse(opt.url))
            .setTitle("Larder: ${opt.name}")
            .setDescription("On-device AI model")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, null, "models/${part(opt).name}")
            .setAllowedOverMetered(true)
            .setRequiresCharging(false)
        val id = dm.enqueue(req)
        settings.setDownload(id, opt.id)
    }

    suspend fun cancel() {
        val s = settings.current()
        if (s.downloadId >= 0) dm.remove(s.downloadId)
        settings.setDownload(-1, "")
    }

    suspend fun delete(opt: ModelOption) {
        file(opt).delete()
        settle()
    }

    /**
     * Puts a finished download in place and brings [installed] and the chosen model up to date.
     * Called wherever a model is about to be used, so a download that ended while Larder was closed counts too.
     */
    suspend fun settle(): DownloadState = withContext(Dispatchers.IO) {
        lock.withLock {
            val state = download()
            if (state is DownloadState.Done) settings.setDownload(-1, "")
            val found = (ModelCatalog.options + ModelCatalog.IMPORTED).filter(::isInstalled)
            if (found.isNotEmpty() && found.none { it.id == settings.current().modelId }) settings.setModel(found.first().id)
            _installed.value = found
            state
        }
    }

    private suspend fun download(): DownloadState {
        val s = settings.current()
        if (s.downloadId < 0) return DownloadState.Idle
        val opt = ModelCatalog.byId(s.downloadModelId) ?: return DownloadState.Idle
        val c = dm.query(DownloadManager.Query().setFilterById(s.downloadId)) ?: return DownloadState.Idle
        return c.use {
            if (!it.moveToFirst()) return if (isInstalled(opt)) DownloadState.Done(opt.id) else DownloadState.Failed(opt.id, "Download was removed")
            fun long(column: String) = it.getLong(it.getColumnIndexOrThrow(column))
            when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    // Where it really went: DownloadManager picks another name when the one asked for is taken.
                    val got = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))?.let { u -> Uri.parse(u).path }?.let(::File) ?: part(opt)
                    if (got.exists() && got != file(opt)) got.renameTo(file(opt))
                    if (isInstalled(opt)) DownloadState.Done(opt.id) else DownloadState.Failed(opt.id, "The downloaded file is not a usable model")
                }
                DownloadManager.STATUS_FAILED -> DownloadState.Failed(
                    opt.id,
                    when (val reason = long(DownloadManager.COLUMN_REASON).toInt()) {
                        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free space on this phone"
                        else -> "Failed (code $reason)"
                    },
                )
                else -> DownloadState.Running(opt.id, long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            }
        }
    }

    /** Looks at the download, and at the files, once a second. */
    fun progress(): Flow<DownloadState> = flow {
        while (true) {
            emit(settle())
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)

    /** Copies the model file at [uri] into Larder and chooses it. Carries on when its screen is left. */
    fun import(uri: Uri) {
        if (importing.value is ImportState.Copying) return
        _importing.value = ImportState.Copying(0, 0)
        importJob = scope.launch(Dispatchers.IO) {
            val part = part(ModelCatalog.IMPORTED)
            var end: ImportState = ImportState.Idle
            try {
                val name = copy(uri, part)
                lock.withLock {
                    check(part.renameTo(file(ModelCatalog.IMPORTED))) { "Couldn't save the file" }
                    settings.setImportedModel(name)
                    settings.setModel(ModelCatalog.IMPORTED.id)
                }
                settle()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                end = ImportState.Failed(t.message ?: "Couldn't read that file")
            } finally {
                part.delete()
                // Last of all: from here on another import may start.
                _importing.value = end
            }
        }
    }

    fun cancelImport() { importJob?.cancel() }

    /** Returns the name of the file. */
    private suspend fun copy(uri: Uri, to: File): String {
        val cr = context.contentResolver
        var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
        var total = 0L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                it.getString(0)?.let { n -> name = n }
                total = it.getLong(1)
            }
        }
        // Looked at before copying gigabytes.
        val ok = cr.openInputStream(uri)?.use(::isModel) ?: error("Couldn't open that file")
        check(ok) { "$name isn't a model Larder can run. Pick a .litertlm file." }
        check(dir().usableSpace > total) { "Not enough free space on this phone" }
        cr.openInputStream(uri)!!.use { from ->
            to.outputStream().use { out ->
                val buffer = ByteArray(1 shl 20)
                var done = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val n = from.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    done += n
                    _importing.value = ImportState.Copying(done, total)
                }
                check(total == 0L || done == total) { "Only part of the file could be read" }
            }
        }
        return name
    }

    private companion object {
        /** Every .litertlm file starts with these eight letters. */
        fun isModel(s: InputStream): Boolean {
            val start = ByteArray(8)
            return runCatching { DataInputStream(s).readFully(start) }.isSuccess && String(start, Charsets.US_ASCII) == "LITERTLM"
        }
    }
}
