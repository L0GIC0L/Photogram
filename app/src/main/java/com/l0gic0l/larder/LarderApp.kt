package com.l0gic0l.larder

import android.app.Application
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.ai.ModelManager
import com.l0gic0l.larder.data.AutoBackupWorker
import com.l0gic0l.larder.data.Backup
import com.l0gic0l.larder.data.BackupFolder
import com.l0gic0l.larder.data.Catalog
import com.l0gic0l.larder.data.Enricher
import com.l0gic0l.larder.data.LarderDatabase
import com.l0gic0l.larder.data.OnlineLookup
import com.l0gic0l.larder.data.Repository
import com.l0gic0l.larder.data.SettingsStore
import com.l0gic0l.larder.notify.ExpiryWorker
import com.l0gic0l.larder.notify.Notifications
import com.l0gic0l.larder.ocr.Ocr
import com.l0gic0l.larder.data.ScanQueue
import com.l0gic0l.larder.data.ScanWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Plain manual dependency container: the app is small enough not to need a DI framework. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(app)
    val db = LarderDatabase.build(app)
    val repo = Repository(app, db)
    val catalog = Catalog(app, scope)
    val models = ModelManager(app, settings, scope)
    val llm = LlmService(app, settings, models)
    val onlineLookup = OnlineLookup(app)
    val enricher = Enricher(catalog, db.aliases(), llm) { if (settings.current().onlineBarcodes) onlineLookup else null }
    val ocr = Ocr(app)
    val backup = Backup(app, db, settings)
    val backupFolder = BackupFolder(app, settings, backup)
    val queue = ScanQueue(app, repo, ocr, enricher, llm, settings) { name, text -> backupFolder.writeLog(name, text) }
}

class LarderApp : Application() {
    lateinit var container: AppContainer
        private set

    /** True while any activity is on screen: no "ready" notification for what the user is watching. */
    @Volatile var inForeground = false
        private set
    private var started = 0

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // A restore the user confirmed goes in place before the database opens.
        Backup.applyPending(this)
        container = AppContainer(this)
        Notifications.createChannel(this)
        ScanWorker.createChannels(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: android.app.Activity) { started++; inForeground = true }
            override fun onActivityStopped(a: android.app.Activity) { started--; inForeground = started > 0 }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        // Home-screen widgets follow what's in stock.
        container.scope.launch { com.l0gic0l.larder.widget.LarderWidget.follow(this@LarderApp, container.repo.items.active()) }
        // Receipts still waiting from last time (app closed or killed mid-read) carry on.
        if (container.queue.hasQueued()) runCatching { ScanWorker.start(this) }
        container.scope.launch {
            // First a finished restore (it may bring back the reminder time), then the schedules.
            container.backup.finishRestore(keep = container.queue.jobs.value.flatMap { it.images }.toSet())
            val s = container.settings.current()
            runCatching { ExpiryWorker.schedule(this@LarderApp, s.reminderHour) }
                .onFailure { android.util.Log.w("Larder", "Could not schedule reminders", it) }
            if (s.autoBackup && s.backupFolder.isNotBlank()) runCatching { AutoBackupWorker.schedule(this@LarderApp, true) }
                .onFailure { android.util.Log.w("Larder", "Could not schedule backups", it) }
        }
        container.scope.launch {
            // Shelf-life estimates changed (1.0.3, and 1.0.6 to follow printed dates): refresh estimated dates once.
            val flag = java.io.File(filesDir, "estimates_v3")
            if (!flag.exists()) runCatching { container.repo.reEstimateExpiries(); flag.writeText("done") }
                .onFailure { android.util.Log.w("Larder", "Could not refresh dates", it) }
            // 1.0.7 shows catalogue names in capitals in title case: fix the ones already saved, once.
            val names = java.io.File(filesDir, "names_v1")
            if (!names.exists()) runCatching { container.repo.tidyNames(); names.writeText("done") }
                .onFailure { android.util.Log.w("Larder", "Could not tidy names", it) }
        }
    }
}
