package com.l0gic0l.larder.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.l0gic0l.larder.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File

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
    val options = listOf(
        ModelOption(
            id = "gemma4-e2b",
            name = "Gemma 4 E2B",
            blurb = "Decodes receipt shorthand the catalogue does not know and answers questions about your stock. 2.6 GB download, about 3 GB of RAM while running.",
            url = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
            fileName = "gemma-4-E2B-it.litertlm",
            sizeBytes = 2_588_147_712,
            recommended = true,
        ),
    )

    fun byId(id: String) = options.firstOrNull { it.id == id }
}

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Running(val modelId: String, val downloaded: Long, val total: Long) : DownloadState
    data class Failed(val modelId: String, val reason: String) : DownloadState
    data class Done(val modelId: String) : DownloadState
}

/** Uses the system DownloadManager: survives app restarts, resumes, shows its own notification. */
class ModelManager(private val context: Context, private val settings: SettingsStore) {
    private val dm = context.getSystemService(DownloadManager::class.java)

    fun dir(): File = File(context.getExternalFilesDir(null), "models").apply { mkdirs() }
    fun file(opt: ModelOption) = File(dir(), opt.fileName)
    fun isInstalled(opt: ModelOption) = file(opt).let { it.exists() && it.length() == opt.sizeBytes }
    fun installed(): List<ModelOption> = ModelCatalog.options.filter(::isInstalled)

    suspend fun start(opt: ModelOption) {
        file(opt).delete()
        val req = DownloadManager.Request(Uri.parse(opt.url))
            .setTitle("Larder: ${opt.name}")
            .setDescription("On-device AI model")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, null, "models/${opt.fileName}")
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

    fun delete(opt: ModelOption) { file(opt).delete() }

    /** Polls DownloadManager once a second while a download is registered. */
    fun progress(): Flow<DownloadState> = flow {
        while (true) {
            val s = settings.current()
            if (s.downloadId < 0) { emit(DownloadState.Idle); delay(1000); continue }
            val c = dm.query(DownloadManager.Query().setFilterById(s.downloadId))
            val state = c?.use {
                if (!it.moveToFirst()) return@use DownloadState.Failed(s.downloadModelId, "Download was removed")
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done(s.downloadModelId)
                    DownloadManager.STATUS_FAILED -> DownloadState.Failed(s.downloadModelId, "Failed (code $reason)")
                    else -> DownloadState.Running(s.downloadModelId, done, total)
                }
            } ?: DownloadState.Idle
            emit(state)
            if (state is DownloadState.Done) {
                settings.setDownload(-1, "")
                if (settings.current().modelId.isBlank()) settings.setModel(state.modelId)
            }
            delay(1000)
        }
    }.flowOn(Dispatchers.IO)
}
