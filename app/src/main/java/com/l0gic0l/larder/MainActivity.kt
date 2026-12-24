package com.l0gic0l.larder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.IntentCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.l0gic0l.larder.ui.LarderRoot
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.ScanViewModel
import com.l0gic0l.larder.ui.motion.AnimationSpeed
import com.l0gic0l.larder.ui.theme.LarderTheme

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_QUEUE = "open_queue"
        /** Home-screen shortcuts (res/xml/shortcuts.xml), widget taps and notifications. */
        const val ACTION_SCAN = "com.l0gic0l.larder.action.SCAN"
        const val ACTION_LIST = "com.l0gic0l.larder.action.LIST"
        const val ACTION_ASK = "com.l0gic0l.larder.action.ASK"
        const val ACTION_HOME = "com.l0gic0l.larder.action.HOME"
        const val ACTION_ITEM = "com.l0gic0l.larder.action.ITEM"
        const val ACTION_SETTINGS = "com.l0gic0l.larder.action.SETTINGS"
        const val EXTRA_ITEM = "item"
        const val EXTRA_PROMPT = "prompt"

        /** Opens Larder for one of the ACTION_ constants, reaching the open app rather than stacking another copy of it. */
        fun link(context: android.content.Context, action: String): Intent = Intent(context, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }

    private val main: MainViewModel by viewModels()
    private val scan: ScanViewModel by viewModels()

    /** Photos or PDFs shared into the app from Photos, Files or email: read them as receipts. */
    private val shared = mutableStateOf<List<Uri>>(emptyList())

    /** Report from the previous run's crash, shown once so it can be copied or shared. */
    private val crashReport = mutableStateOf<String?>(null)

    /** Opened from the "receipts ready" notification. */
    private val openQueue = mutableStateOf(false)

    /** Opened from a home-screen shortcut or widget, until it's been acted on. */
    private val shortcut = mutableStateOf<Shortcut?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // When Android brings the app back after closing it in the background, it hands over the
        // original intent again: that share was already read the first time.
        if (savedInstanceState == null) handleShare(intent)
        crashReport.value = runCatching { CrashLog.pending(this) }.getOrNull()
        AnimationSpeed.refresh(this)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        setContent(parent = if (AnimationSpeed.inWindow) window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle) else null) {
            val settings by main.settings.collectAsStateWithLifecycle()
            val s = settings ?: return@setContent
            LarderTheme(s.look) {
                LarderRoot(main = main, scan = scan, settings = s, shared = shared, openQueue = openQueue, shortcut = shortcut)
                crashReport.value?.let { report ->
                    CrashDialog(report) { CrashLog.clear(this); crashReport.value = null }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_QUEUE, false) == true) {
            intent.removeExtra(EXTRA_OPEN_QUEUE)
            openQueue.value = true
            com.l0gic0l.larder.data.ScanWorker.clearReadyNotice(this)
        }
        Shortcut.from(intent)?.let {
            shortcut.value = it
            intent?.action = null
            return
        }
        val uris = when (intent?.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            intent?.action = null // nor read again by a configuration change
            shared.value = uris
        }
    }
}

/** What a home-screen shortcut, widget tap or notification asked to open: one of MainActivity's ACTION_ constants. */
data class Shortcut(val action: String, val itemId: Long? = null, val prompt: String? = null) {
    companion object {
        private val actions = setOf(
            MainActivity.ACTION_SCAN, MainActivity.ACTION_LIST, MainActivity.ACTION_ASK, MainActivity.ACTION_HOME, MainActivity.ACTION_ITEM,
            MainActivity.ACTION_SETTINGS,
        )

        fun from(intent: Intent?): Shortcut? {
            val action = intent?.action?.takeIf { it in actions } ?: return null
            return Shortcut(
                action,
                itemId = intent.getLongExtra(MainActivity.EXTRA_ITEM, -1).takeIf { it >= 0 },
                prompt = intent.getStringExtra(MainActivity.EXTRA_PROMPT),
            )
        }
    }
}

/** Launches Google's on-device document scanner (edge detection, crop, de-skew, gallery import). */
@Composable
fun rememberDocumentScanner(pageLimit: Int, onResult: (List<Uri>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val pages = runCatching { GmsDocumentScanningResult.fromActivityResultIntent(res.data)?.pages?.map { it.imageUri } }
                .onFailure { toast(context, "Couldn't read the scan: ${it.message}") }
                .getOrNull().orEmpty()
            if (pages.isNotEmpty()) onResult(pages)
        }
    }
    return launch@{
        val activity = context.findActivity() ?: return@launch toast(context, "Scanner needs an activity")
        runCatching {
            val opts = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(pageLimit)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            GmsDocumentScanning.getClient(opts).getStartScanIntent(activity)
                .addOnSuccessListener { sender ->
                    runCatching { launcher.launch(IntentSenderRequest.Builder(sender).build()) }
                        .onFailure { toast(context, "Scanner failed to open: ${it.message}") }
                }
                .addOnFailureListener { e -> toast(context, "Scanner unavailable: ${e.message}") }
        }.onFailure { toast(context, "Scanner unavailable: ${it.message}") }
    }
}

private fun toast(context: android.content.Context, msg: String) {
    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
}

private tailrec fun android.content.Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun RequestNotificationPermissionOnce() {
    if (Build.VERSION.SDK_INT < 33) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

@Composable
private fun CrashDialog(report: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text("Larder crashed last time") },
        text = {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text("Copy or share this report so the problem can be fixed.")
                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(12.dp))
                androidx.compose.foundation.text.selection.SelectionContainer {
                    androidx.compose.material3.Text(
                        report,
                        modifier = androidx.compose.ui.Modifier.heightIn(max = 320.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                            .horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton({
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                    .putExtra(Intent.EXTRA_SUBJECT, "Larder crash report")
                context.startActivity(Intent.createChooser(send, "Share crash report"))
            }) { androidx.compose.material3.Text("Share") }
        },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                androidx.compose.material3.TextButton({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(report)) }) { androidx.compose.material3.Text("Copy") }
                androidx.compose.material3.TextButton(onDismiss) { androidx.compose.material3.Text("Dismiss") }
            }
        },
    )
}
