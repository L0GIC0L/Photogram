package com.l0gic0l.larder.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.l0gic0l.larder.MainActivity
import com.l0gic0l.larder.Shortcut
import com.l0gic0l.larder.RequestNotificationPermissionOnce
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.estimateExpiry
import com.l0gic0l.larder.domain.CatalogProduct
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.CookIdeas
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.rememberDocumentScanner
import com.l0gic0l.larder.ui.chat.ChatScreen
import com.l0gic0l.larder.ui.home.HomeScreen
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.expressive.TabPages
import com.l0gic0l.larder.ui.expressive.stackShape
import com.l0gic0l.larder.ui.insights.InsightsScreen
import com.l0gic0l.larder.ui.item.EditFields
import com.l0gic0l.larder.ui.item.ItemDetailPane
import com.l0gic0l.larder.ui.item.ItemEditorDialog
import com.l0gic0l.larder.ui.pantry.ItemRow
import com.l0gic0l.larder.ui.pantry.PantryList
import com.l0gic0l.larder.ui.pantry.ThingsList
import com.l0gic0l.larder.ui.receipts.ReceiptDetailPane
import com.l0gic0l.larder.ui.receipts.ReceiptList
import com.l0gic0l.larder.ui.scan.ReviewScreen
import com.l0gic0l.larder.ui.settings.LarderSettings
import com.l0gic0l.larder.ui.settings.PAGE_AI
import com.l0gic0l.larder.ui.settings.PAGE_BACKUPS
import com.l0gic0l.larder.ui.shopping.ShoppingScreen
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.net.URLEncoder
import java.time.LocalDate

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    PANTRY("Pantry", Icons.Filled.Kitchen),
    THINGS("Things", Icons.Filled.Category),
    RECEIPTS("Receipts", Icons.AutoMirrored.Filled.ReceiptLong),
    LIST("List", Icons.Filled.ShoppingCart),
    INSIGHTS("Insights", Icons.Filled.Insights),
}

@Composable
fun LarderRoot(
    main: MainViewModel, scan: ScanViewModel, settings: AppSettings, shared: MutableState<List<Uri>>,
    openQueue: MutableState<Boolean> = remember { mutableStateOf(false) },
    shortcut: MutableState<Shortcut?> = remember { mutableStateOf(null) },
) {
    val nav = rememberNavController()
    val showReview = {
        if (nav.currentDestination?.route != "review") nav.navigate("review") { launchSingleTop = true }
    }
    val scanLauncher = rememberDocumentScanner(pageLimit = 5) { uris ->
        scan.process(uris)
        showReview()
    }
    val openJob: (String) -> Unit = { id -> scan.open(id); showReview() }
    // Several photos: separate receipts, or one long receipt in parts? PDFs are each a receipt.
    var askHowMany by remember { mutableStateOf<List<Uri>?>(null) }
    val importFiles: (List<Uri>) -> Unit = { uris ->
        when {
            uris.size == 1 -> { scan.process(uris); showReview() }
            uris.none(scan::isPdf) -> askHowMany = uris
            else -> { scan.importSeparately(uris); showReview() }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importFiles(uris)
    }
    val pickFiles = { importLauncher.launch(arrayOf("image/*", "application/pdf")) }
    LaunchedEffect(shared.value) {
        shared.value.takeIf { it.isNotEmpty() }?.let { uris ->
            shared.value = emptyList()
            importFiles(uris)
        }
    }
    askHowMany?.let { uris ->
        AlertDialog(
            onDismissRequest = { askHowMany = null },
            title = { Text("${uris.size} photos") },
            text = { Text("Separate receipts, or one long receipt in parts?") },
            confirmButton = { TextButton({ askHowMany = null; scan.importSeparately(uris); showReview() }) { Text("Separate receipts") } },
            dismissButton = { TextButton({ askHowMany = null; scan.process(uris); showReview() }) { Text("One long receipt") } },
        )
    }
    // Tapped "ready to check": open the oldest receipt waiting for a look.
    LaunchedEffect(openQueue.value) {
        if (openQueue.value) {
            openQueue.value = false
            scan.queue.value.firstOrNull { it.status == com.l0gic0l.larder.data.ScanJob.Status.READY }?.let { openJob(it.id) }
        }
    }

    val openChat: (String?) -> Unit = { prompt -> nav.navigate("chat?q=" + URLEncoder.encode(prompt ?: "", "UTF-8")) }
    // Home-screen shortcuts and widget taps. Those for a tab or an item are handled by Home, which owns the tabs.
    LaunchedEffect(shortcut.value) {
        val s = shortcut.value ?: return@LaunchedEffect
        when (s.action) {
            MainActivity.ACTION_SCAN -> { shortcut.value = null; scanLauncher() }
            MainActivity.ACTION_ASK -> { shortcut.value = null; openChat(s.prompt) }
            // Only the notice of a failed backup opens Settings.
            MainActivity.ACTION_SETTINGS -> { shortcut.value = null; nav.navigate("settings?page=$PAGE_BACKUPS") { launchSingleTop = true } }
            else -> nav.popBackStack("home", inclusive = false)
        }
    }

    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    NavHost(
        nav, startDestination = "home",
        enterTransition = { slideInHorizontally(slide) { it / 3 } + fadeIn(fade) },
        exitTransition = { slideOutHorizontally(slide) { -it / 3 } + fadeOut(fade) },
        popEnterTransition = { slideInHorizontally(slide) { -it / 3 } + fadeIn(fade) },
        popExitTransition = { slideOutHorizontally(slide) { it / 3 } + fadeOut(fade) },
    ) {
        composable("home") {
            Home(
                main = main, settings = settings, scan = scan,
                onScan = scanLauncher, onImport = pickFiles, onOpenJob = openJob,
                onSettings = { nav.navigate("settings") },
                onGetModel = { nav.navigate("settings?page=$PAGE_AI") },
                onChat = openChat,
                shortcut = shortcut,
            )
        }
        composable("review") {
            ReviewScreen(scan, onClose = { nav.popBackStack() }, onSaved = { nav.popBackStack() }, onScanAnother = scanLauncher)
        }
        composable("settings?page={page}") { entry -> LarderSettings(main, settings, entry.arguments?.getString("page"), onBack = { nav.popBackStack() }) }
        composable("chat?q={q}") { entry ->
            val q = entry.arguments?.getString("q")
            ChatScreen(viewModel(), q, onBack = { nav.popBackStack() }, onOpenSettings = { nav.navigate("settings?page=$PAGE_AI") })
        }
    }
}

@Composable
private fun Home(
    main: MainViewModel,
    settings: AppSettings,
    scan: ScanViewModel,
    onScan: () -> Unit,
    onImport: () -> Unit,
    onOpenJob: (String) -> Unit,
    onSettings: () -> Unit,
    onGetModel: () -> Unit,
    onChat: (String?) -> Unit,
    shortcut: MutableState<Shortcut?>,
) {
    val startTab = Tab.entries.firstOrNull { it.name == settings.startTab } ?: Tab.HOME
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editorSeed by remember { mutableStateOf<EditFields?>(null) }
    var openItem by remember { mutableStateOf<Long?>(null) }
    var jumpToReceipt by remember { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val undo = com.l0gic0l.larder.ui.pantry.rememberUndoBar(snackbar)
    val active by main.active.collectAsStateWithLifecycle()
    val receipts by main.receipts.collectAsStateWithLifecycle()
    val shopping by main.shopping.collectAsStateWithLifecycle()
    val restock by main.restock.collectAsStateWithLifecycle()
    val stats by main.stats.collectAsStateWithLifecycle()
    val prices by main.prices.collectAsStateWithLifecycle()
    val queue by scan.queue.collectAsStateWithLifecycle()
    val overview by main.overview.collectAsStateWithLifecycle()

    if (!settings.onboarded) Welcome(main, onDone = main::setOnboarded, onGetModel = { main.setOnboarded(); onGetModel() })
    else RequestNotificationPermissionOnce()
    LaunchedEffect(shortcut.value) {
        val s = shortcut.value ?: return@LaunchedEffect
        when (s.action) {
            MainActivity.ACTION_LIST -> tab = Tab.LIST
            MainActivity.ACTION_HOME -> tab = Tab.HOME
            MainActivity.ACTION_ITEM -> {
                val kind = active?.firstOrNull { it.id == s.itemId }?.kind
                openItem = s.itemId
                tab = if (kind == null || kind == Kind.FOOD) Tab.PANTRY else Tab.THINGS
            }
            else -> return@LaunchedEffect
        }
        shortcut.value = null
        searching = false
    }
    // Back from another tab goes to the one Larder opens on, then leaves.
    BackHandler(enabled = !searching && tab != startTab) { tab = startTab }

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            Tab.entries.forEach { t ->
                item(
                    selected = t == tab,
                    onClick = { tab = t; searching = false },
                    icon = { Icon(t.icon, null) },
                    label = { Text(t.label) },
                )
            }
        },
    ) {
        val scroll = TopAppBarDefaults.pinnedScrollBehavior()
        Scaffold(
            modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
            topBar = {
                if (searching) SearchBarTop(main, onClose = { searching = false; main.query.value = "" })
                else TopAppBar(
                    title = { Text(if (tab == Tab.HOME) "Larder" else tab.label) },
                    scrollBehavior = scroll,
                    actions = {
                        IconButton({ searching = true }) { Icon(Icons.Filled.Search, "Search") }
                        IconButton({ onChat(null) }) { Icon(Icons.Filled.AutoAwesome, "Ask Larder") }
                        IconButton({ adding = true }) { Icon(Icons.Filled.Add, "Add item") }
                        IconButton(onSettings) { Icon(Icons.Filled.Settings, "Settings") }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                if (!searching && tab != Tab.LIST && tab != Tab.INSIGHTS) {
                    ExtendedFloatingActionButton(
                        onClick = onScan,
                        icon = { Icon(Icons.Filled.DocumentScanner, null) },
                        text = { Text("Scan receipt") },
                    )
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) { pad ->
            Column(Modifier.padding(pad)) {
                if (!searching) com.l0gic0l.larder.ui.scan.QueueBar(queue, onOpenJob)
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                if (searching) {
                    SearchResults(main) { id -> openItem = id }
                } else TabPages(tab.ordinal) { shown ->
                    // While one page slides out for another, only the one that stays may take what is to be opened.
                    val here = shown == tab.ordinal
                    when (Tab.entries[shown]) {
                    Tab.PANTRY -> ItemsListDetail(main, openItem.takeIf { here }, onConsumed = { openItem = null }, onOpenReceipt = { jumpToReceipt = it; tab = Tab.RECEIPTS }) { sel, open ->
                        PantryList(main, active, sel, undo, open, onRecipes = { onChat(CookIdeas.MORE_IDEAS_PROMPT) }, onScan = onScan)
                    }
                    Tab.THINGS -> ItemsListDetail(main, openItem.takeIf { here }, onConsumed = { openItem = null }, onOpenReceipt = { jumpToReceipt = it; tab = Tab.RECEIPTS }) { sel, open ->
                        ThingsList(main, active, sel, undo, open, onScan = onScan)
                    }
                    Tab.RECEIPTS -> ReceiptsListDetail(main, receipts, jumpToReceipt.takeIf { here }, onConsumed = { jumpToReceipt = null }, onScan = onScan)
                    Tab.LIST -> ShoppingScreen(main, shopping, restock, prices)
                    Tab.INSIGHTS -> InsightsScreen(stats, hasData = !receipts.isNullOrEmpty(), prices = prices, budget = settings.monthlyBudget)
                    Tab.HOME -> HomeScreen(
                        vm = main, undo = undo,
                        overview = overview, stock = active.orEmpty(), shopping = shopping, stats = stats, budget = settings.monthlyBudget,
                        empty = active?.isEmpty() == true && receipts?.isEmpty() == true,
                        hasReceipts = !receipts.isNullOrEmpty(),
                        onOpenItem = { item -> openItem = item.id; tab = if (item.kind == Kind.FOOD) Tab.PANTRY else Tab.THINGS },
                        onGo = { tab = it },
                        onCook = { onChat(CookIdeas.recipePrompt(it)) },
                        onMoreIdeas = { onChat(CookIdeas.MORE_IDEAS_PROMPT) },
                        onScan = onScan,
                    )
                    }
                }
                }
            }
        }
    }

    // Search result tapped: show it full screen above everything.
    if (searching && openItem != null) {
        androidx.compose.ui.window.Dialog({ openItem = null }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            ItemDetailPane(main, openItem!!, showBack = true, onBack = { openItem = null }, onOpenReceipt = { rid ->
                openItem = null; searching = false; jumpToReceipt = rid; tab = Tab.RECEIPTS
            })
        }
    }

    if (adding) AddSheet(
        main,
        onDismiss = { adding = false },
        onScanReceipt = { adding = false; onScan() },
        onImport = { adding = false; onImport() },
        onPick = { seed -> adding = false; editorSeed = seed },
    )
    editorSeed?.let { seed ->
        ItemEditorDialog("Add item", seed, onDismiss = { editorSeed = null }) { f ->
            main.addManual(
                ItemEntity(
                    name = f.name.trim(), brand = f.brand.trim(), category = f.category,
                    storage = if (f.category.kind == Kind.FOOD) f.storage else Storage.NONE,
                    quantity = f.quantity.toDoubleOrNull() ?: 1.0, price = f.price.toDoubleOrNull() ?: 0.0,
                    purchaseDate = f.purchase, expiryDate = f.expiry, expiryEstimated = !f.expiryManual,
                    returnBy = f.returnBy, warrantyUntil = f.warrantyUntil, location = f.location, notes = f.notes,
                    source = MatchSource.MANUAL,
                )
            )
            editorSeed = null
            tab = if (f.category.kind == Kind.FOOD) Tab.PANTRY else Tab.THINGS
        }
    }
}

/** List on the left, detail on the right when unfolded; one at a time (with back) when folded. */
@Composable
private fun ItemsListDetail(
    main: MainViewModel,
    externalOpen: Long?,
    onConsumed: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
    list: @Composable (selected: Long?, open: (Long) -> Unit) -> Unit,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<Long>()
    val scope = rememberCoroutineScope()
    val open: (Long) -> Unit = { id -> scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) } }
    LaunchedEffect(externalOpen) { externalOpen?.let { open(it); onConsumed() } }
    val selected = navigator.currentDestination?.contentKey
    val detailHidden = navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Hidden
    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = { AnimatedPane { list(selected, open) } },
        detailPane = {
            AnimatedPane {
                if (selected != null) {
                    val showBack = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Hidden
                    ItemDetailPane(main, selected, showBack = showBack, onBack = { scope.launch { navigator.navigateBack() } }, onOpenReceipt = onOpenReceipt)
                } else if (!detailHidden) {
                    com.l0gic0l.larder.ui.components.EmptyState("👈", "Pick something", "Details, dates and actions show up here.")
                }
            }
        },
    )
}

@Composable
private fun ReceiptsListDetail(
    main: MainViewModel,
    receipts: List<com.l0gic0l.larder.data.ReceiptSummary>?,
    externalOpen: Long?,
    onConsumed: () -> Unit,
    onScan: () -> Unit,
) {
    val navigator = rememberListDetailPaneScaffoldNavigator<Long>()
    val scope = rememberCoroutineScope()
    var itemOverlay by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(externalOpen) {
        externalOpen?.let { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, it); onConsumed() }
    }
    val selected = navigator.currentDestination?.contentKey
    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = {
            AnimatedPane {
                ReceiptList(receipts, selected, onOpen = { id -> scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) } }, onScan = onScan)
            }
        },
        detailPane = {
            AnimatedPane {
                if (selected != null) {
                    val showBack = navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Hidden
                    ReceiptDetailPane(main, selected, showBack, onBack = { scope.launch { navigator.navigateBack() } }, onOpenItem = { itemOverlay = it })
                }
            }
        },
    )
    itemOverlay?.let { id ->
        androidx.compose.ui.window.Dialog({ itemOverlay = null }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            ItemDetailPane(main, id, showBack = true, onBack = { itemOverlay = null }, onOpenReceipt = { itemOverlay = null })
        }
    }
}

@Composable
private fun SearchBarTop(main: MainViewModel, onClose: () -> Unit) {
    val q by main.query.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BackHandler(onBack = onClose)
    TopAppBar(
        navigationIcon = { IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close search") } },
        title = {
            TextField(
                q, { main.query.value = it }, Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("Search everything you own") }, singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        },
    )
}

@Composable
private fun SearchResults(main: MainViewModel, onOpen: (Long) -> Unit) {
    val found by main.searchResults.collectAsStateWithLifecycle()
    val q by main.query.collectAsStateWithLifecycle()
    val results = found.orEmpty()
    if (q.isNotBlank() && found?.isEmpty() == true) {
        com.l0gic0l.larder.ui.components.EmptyState("🔍", "Nothing matches “$q”", "Searches names, brands, stores, places, notes and receipt text.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsIndexed(results, key = { _, i -> i.id }) { at, i ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 1.dp)) {
                ItemRow(i, false, stackShape(at, results.size), onOpen)
                if (i.status != com.l0gic0l.larder.domain.ItemStatus.ACTIVE)
                    Text(i.status.label, Modifier.padding(start = 88.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AddSheet(main: MainViewModel, onDismiss: () -> Unit, onScanReceipt: () -> Unit, onImport: () -> Unit, onPick: (EditFields) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<CatalogProduct>>(emptyList()) }
    LaunchedEffect(text) { matches = if (text.length >= 3) main.searchCatalog(text) else emptyList() }
    val today = LocalDate.now()

    fun seedFrom(name: String, brand: String, cat: Category) = EditFields(
        name = name, brand = brand, category = cat, storage = if (cat.isFood) cat.defaultStorage else Storage.NONE,
        quantity = "1", price = "", purchase = today, expiry = estimateExpiry(cat, cat.defaultStorage, today), expiryManual = false,
        returnBy = cat.returnDays?.let { today.plusDays(it.toLong()) }, warrantyUntil = cat.warrantyDays?.let { today.plusDays(it.toLong()) },
        location = "", notes = "",
    )

    val settings by main.settings.collectAsStateWithLifecycle()
    var askOnline by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf(false) }
    fun seedFrom(p: CatalogProduct) =
        seedFrom(p.name, p.brand, p.category ?: com.l0gic0l.larder.domain.CategoryRules.categorize(p.displayName) ?: Category.OTHER)
    fun notFound(code: String) {
        android.widget.Toast.makeText(ctx, "Barcode $code wasn't found: type the name", android.widget.Toast.LENGTH_LONG).show()
        onPick(seedFrom("", "", Category.OTHER).copy(notes = "Barcode $code"))
    }
    fun lookOnline(code: String) = scope.launch {
        looking = true
        val p = try { main.lookupOnline(code) } finally { looking = false }
        if (p != null) onPick(seedFrom(p)) else notFound(code)
    }
    askOnline?.let { code ->
        var always by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { askOnline = null },
            icon = { Icon(Icons.Filled.QrCodeScanner, null) },
            title = { Text("Look it up online?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Barcode $code isn't in Larder's catalogues. Open Food Facts may know it; only the number is sent.")
                    Row(Modifier.fillMaxWidth().clickable { always = !always }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(always, { always = it })
                        Text("Always look up unknown barcodes")
                    }
                }
            },
            confirmButton = {
                TextButton({ askOnline = null; if (always) main.setOnlineBarcodes(true); lookOnline(code) }) { Text("Look it up") }
            },
            dismissButton = { TextButton({ askOnline = null; notFound(code) }) { Text("Type it in") } },
        )
    }

    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            ListItem(
                modifier = Modifier.clickable(onClick = onScanReceipt),
                leadingContent = { Icon(Icons.Filled.DocumentScanner, null) },
                headlineContent = { Text("Scan a receipt") },
                supportingContent = { Text("Up to 5 pages, or import a photo") },
            )
            ListItem(
                modifier = Modifier.clickable(onClick = onImport),
                leadingContent = { Icon(Icons.Filled.FileOpen, null) },
                headlineContent = { Text("Import photos or a PDF") },
                supportingContent = { Text("Saved receipt photos or an e-receipt") },
            )
            ListItem(
                modifier = Modifier.clickable {
                    scope.launch {
                        val code = runCatching { GmsBarcodeScanning.getClient(ctx).startScan().await().rawValue }.getOrNull() ?: return@launch
                        val p = main.lookupBarcode(code)
                        when {
                            p != null -> onPick(seedFrom(p))
                            settings?.onlineBarcodes == true -> lookOnline(code)
                            else -> askOnline = code
                        }
                    }
                },
                leadingContent = { Icon(Icons.Filled.QrCodeScanner, null) },
                headlineContent = { Text("Scan a barcode") },
                supportingContent = { Text(if (looking) "Looking it up on Open Food Facts…" else "Checks the offline catalogues first") },
                trailingContent = if (looking) ({ LoadingIndicator(Modifier.size(28.dp)) }) else null,
            )
            ListItem(
                modifier = Modifier.clickable {
                    val cat = com.l0gic0l.larder.domain.CategoryRules.categorize(text) ?: Category.OTHER
                    onPick(seedFrom(text.trim(), "", cat))
                },
                leadingContent = { Icon(Icons.Filled.Edit, null) },
                headlineContent = { Text("Type it in") },
                supportingContent = { Text("Gifts, or anything without a receipt") },
            )
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Or search the catalogue: “hummus”, “brioche”…") }, singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            matches.forEach { p ->
                ListItem(
                    modifier = Modifier.clickable { onPick(seedFrom(p.name, p.brand, p.category ?: Category.OTHER)) },
                    leadingContent = { CategoryBadge(p.category ?: Category.OTHER, 36.dp) },
                    headlineContent = { Text(p.name) },
                    supportingContent = { Text(listOf(p.brand, p.size).filter { it.isNotBlank() }.joinToString(" · ")) },
                )
            }
        }
    }
}

@Composable
private fun Welcome(main: MainViewModel, onDone: () -> Unit, onGetModel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        icon = { Text("🫙", style = MaterialTheme.typography.displaySmall) },
        title = { Text("Welcome to Larder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("• Scan receipts. They're read on this phone; nothing is uploaded.")
                Text("• Food goes to Pantry with use-by dates. Everything else goes to Things.")
                Text("• Swipe right when it's used up, left when it's binned.")
                Text("• For receipt shorthand, get the AI model (2.6 GB, once, on Wi-Fi).")
            }
        },
        confirmButton = { TextButton(onGetModel) { Text("Get the AI model") } },
        dismissButton = { TextButton(onDone) { Text("Later") } },
    )
}
