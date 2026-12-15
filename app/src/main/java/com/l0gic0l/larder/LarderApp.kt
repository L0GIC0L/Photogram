package com.l0gic0l.larder

import android.app.Application
import com.l0gic0l.larder.ai.LlmService
import com.l0gic0l.larder.ai.ModelManager
import com.l0gic0l.larder.data.Catalog
import com.l0gic0l.larder.data.Enricher
import com.l0gic0l.larder.data.LarderDatabase
import com.l0gic0l.larder.data.Repository
import com.l0gic0l.larder.data.SettingsStore
import com.l0gic0l.larder.notify.ExpiryWorker
import com.l0gic0l.larder.notify.Notifications
import com.l0gic0l.larder.ocr.Ocr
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
    val models = ModelManager(app, settings)
    val llm = LlmService(app, settings, models)
    val enricher = Enricher(catalog, db.aliases(), llm)
    val ocr = Ocr(app)
}

class LarderApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        container = AppContainer(this)
        Notifications.createChannel(this)
        container.scope.launch {
            // Shelf-life rules improved in 1.0.3: refresh estimated dates once.
            val flag = java.io.File(filesDir, "estimates_v2")
            if (!flag.exists()) runCatching { container.repo.reEstimateExpiries(); flag.writeText("done") }
                .onFailure { android.util.Log.w("Larder", "Could not refresh dates", it) }
        }
        container.scope.launch {
            runCatching { ExpiryWorker.schedule(this@LarderApp, container.settings.current().reminderHour) }
                .onFailure { android.util.Log.w("Larder", "Could not schedule reminders", it) }
        }
    }
}
