package id.ac.pens.care

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import id.ac.pens.care.data.CareAccessException
import id.ac.pens.care.data.CareSession
import id.ac.pens.care.data.CareSnapshot
import id.ac.pens.care.data.CareStore
import id.ac.pens.care.data.DemoCareSession
import id.ac.pens.care.data.ReportDetail
import id.ac.pens.care.data.SupabaseCare
import id.ac.pens.care.data.SupabaseResponseException
import id.ac.pens.care.data.Role
import id.ac.pens.care.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CareApplication : Application() {
    private val store by lazy { CareStore(this) }
    private val cloud by lazy {
        BuildConfig.SUPABASE_URL.takeIf { it.isNotEmpty() }
            ?.let { SupabaseCare(it, BuildConfig.SUPABASE_PUBLISHABLE_KEY) }
    }
    internal val cloudEnabled get() = cloud != null
    internal var session by mutableStateOf<CareSession?>(null)

    internal fun signIn(username: String, password: String): CareSession {
        cloud?.let { return it.signIn(username, password) }
        val role = Role.authenticate(username, password)
            ?: (if (password == Role.DEMO_PASSWORD) store.roleForEmail(username) else null)
            ?: throw CareAccessException("Nama pengguna atau kata sandi salah.")
        return DemoCareSession(role, store)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = android.graphics.Color.TRANSPARENT
        val lightBars = SystemBarStyle.light(transparent, transparent)
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
        val care = application as CareApplication
        setContent {
            CareTheme {
                CareApp(care)
            }
        }
    }
}

private enum class Route { HOME, FORM, TRACK, EQUIPMENT, ACCOUNT, PROFILE, ABOUT, FEEDBACK, REPORT, ITEM }
private val Route.isSettings: Boolean
    get() = this == Route.ACCOUNT || this == Route.PROFILE || this == Route.ABOUT || this == Route.FEEDBACK
private data class Tab(val route: Route, val label: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CareApp(care: CareApplication) {
    var route by rememberSaveable { mutableStateOf(Route.HOME) }
    var reportBack by rememberSaveable { mutableStateOf(Route.TRACK) }
    var equipmentBack by rememberSaveable { mutableStateOf(Route.HOME) }
    var selectedReportId by rememberSaveable { mutableLongStateOf(0L) }
    var selectedItemId by rememberSaveable { mutableLongStateOf(0L) }
    var reportFilter by rememberSaveable { mutableStateOf(ReportFilter.ALL) }
    var snapshot by remember { mutableStateOf<CareSnapshot?>(null) }
    var detail by remember { mutableStateOf<ReportDetail?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var loadRetry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val snackbars = remember { SnackbarHostState() }
    val screenState = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()

    val session = care.session

    LaunchedEffect(session, route, selectedReportId, loadRetry, busy) {
        val active = session ?: return@LaunchedEffect
        if (busy || route.isSettings || route == Route.FORM) return@LaunchedEffect
        loadError = null
        refreshing = true
        try {
            val current = withContext(Dispatchers.IO) { active.snapshot() }
            snapshot = current
            if (route == Route.REPORT) {
                detail = withContext(Dispatchers.IO) { active.detail(selectedReportId) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: CareAccessException) {
            loadError = e.userMessage
        } catch (e: Exception) {
            android.util.Log.e("PensCare", "Failed to load data", e)
            loadError = "Data belum bisa dibuka. Periksa koneksi dan coba lagi."
        } finally {
            refreshing = false
        }
    }

    fun logout() {
        val active = care.session ?: return
        if (busy) return
        screenState.removeState("report-form")
        snapshot = null
        detail = null
        care.session = null
        snackbars.currentSnackbarData?.dismiss()
        scope.launch(Dispatchers.IO) { active.signOut() }
    }

    fun showReports(filter: ReportFilter = ReportFilter.ALL) {
        reportFilter = filter
        route = Route.TRACK
    }

    fun openReport(id: Long, from: Route) {
        reportBack = from
        selectedReportId = id
        detail = null
        route = Route.REPORT
    }

    fun goBack() {
        loadError = null
        route = when (route) {
            Route.PROFILE, Route.ABOUT, Route.FEEDBACK -> Route.ACCOUNT
            Route.REPORT -> reportBack
            Route.ITEM -> Route.EQUIPMENT
            Route.EQUIPMENT -> equipmentBack
            else -> Route.HOME
        }
    }

    fun <T> write(message: String, action: () -> T, success: (T) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { action() }
                success(result)
                if (message.isNotEmpty()) launch { snackbars.showSnackbar(message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("PensCare", "Failed to save change", e)
                val error = when {
                    e is CareAccessException -> e.userMessage
                    e is SupabaseResponseException && e.status == 409 -> "Data sudah diperbarui. Periksa data terbaru."
                    e is SupabaseResponseException && e.status == 403 -> "Akun tidak memiliki izin untuk perubahan ini."
                    else -> "Penyimpanan belum dapat dikonfirmasi. Silakan coba lagi."
                }
                launch { snackbars.showSnackbar(error) }
            } finally {
                busy = false
            }
        }
    }

    if (session == null) {
        LoginScreen(care.cloudEnabled, care::signIn) { signedIn ->
            screenState.removeState("report-form")
            route = Route.HOME
            snapshot = null
            detail = null
            care.session = signedIn
        }
        return
    }

    var profile by remember(session) { mutableStateOf(session.profile) }
    val account = session.role
    val loadPhoto: (Long) -> ByteArray? = remember(session, loadRetry) { session::photo }
    val loadEquipmentPhoto = remember(session, loadRetry) { session::equipmentPhoto }
    val tabs = if (account == Role.STAFF) listOf(
        Tab(Route.HOME, "Beranda", Icons.Rounded.Home),
        Tab(Route.ACCOUNT, "Pengaturan", Icons.Rounded.Settings)
    ) else listOf(
        Tab(Route.HOME, "Dasbor", Icons.Rounded.Home),
        Tab(Route.TRACK, "Laporan", Icons.AutoMirrored.Rounded.List),
        Tab(Route.EQUIPMENT, "Peralatan", Icons.Rounded.Build),
        Tab(Route.ACCOUNT, "Pengaturan", Icons.Rounded.Settings)
    )
    val activeTab = when (route) {
        Route.PROFILE, Route.ABOUT, Route.FEEDBACK -> Route.ACCOUNT
        Route.FORM, Route.TRACK -> if (account == Role.STAFF) Route.HOME else route
        Route.REPORT -> when {
            account == Role.STAFF -> Route.HOME
            reportBack == Route.ITEM -> Route.EQUIPMENT
            reportBack == Route.HOME -> Route.HOME
            else -> Route.TRACK
        }
        Route.ITEM, Route.EQUIPMENT -> if (account == Role.STAFF) Route.HOME else Route.EQUIPMENT
        else -> route
    }

    BackHandler(enabled = route != Route.HOME || busy) {
        if (!busy) goBack()
    }

    Scaffold(
        containerColor = Canvas,
        snackbarHost = { SnackbarHost(snackbars) },
        bottomBar = {
            Column {
                HorizontalDivider(color = Line)
                NavigationBar(containerColor = White, tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab.route,
                            onClick = {
                                if (!busy) {
                                    if (loadError != null) loadRetry++
                                    when (tab.route) {
                                        Route.TRACK -> showReports()
                                        Route.EQUIPMENT -> {
                                            equipmentBack = Route.HOME
                                            route = Route.EQUIPMENT
                                        }
                                        else -> route = tab.route
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = Ice, selectedIconColor = Blue, selectedTextColor = Blue,
                                unselectedIconColor = Muted, unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        }
    ) { insets ->
        val current = snapshot
        val refreshable = care.cloudEnabled && !route.isSettings && route != Route.FORM
        val refreshEnabled = refreshable && !busy && !refreshing
        val refreshState = key(route, selectedReportId, selectedItemId) { rememberPullToRefreshState() }
        val onRefresh: () -> Unit = {
            if (refreshEnabled) {
                refreshing = true
                loadRetry++
            }
        }
        Box(
            Modifier.fillMaxSize().padding(insets)
                .pullToRefresh(
                    state = refreshState,
                    isRefreshing = refreshable && refreshing,
                    enabled = refreshEnabled,
                    onRefresh = onRefresh
                )
                .semantics {
                    if (refreshEnabled) {
                        customActions = listOf(CustomAccessibilityAction("Muat ulang") {
                            onRefresh()
                            true
                        })
                    }
                }
        ) {
            Column(Modifier.fillMaxSize()) {
                val error = loadError
                if (error != null && !route.isSettings && route != Route.FORM) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(error)
                        TextButton(onClick = { loadRetry++ }) { Text("Coba lagi") }
                    }
                } else if (current == null && !route.isSettings && route != Route.FORM) {
                    Loading()
                } else when (route) {
                    Route.HOME -> HomeScreen(
                        account, profile, checkNotNull(current), loadPhoto, onNew = { route = Route.FORM },
                        onEquipment = {
                            equipmentBack = Route.HOME
                            route = Route.EQUIPMENT
                        },
                        onReports = ::showReports, onReport = { openReport(it, Route.HOME) }
                    )
                    Route.FORM -> if (account == Role.STAFF) {
                        screenState.SaveableStateProvider("report-form") {
                            ReportForm(busy, ::goBack) { draftKey, draft, photo ->
                                write("Laporan berhasil dikirim.", {
                                    session.submit(draftKey, draft, photo?.readBytes())
                                }) { reportId ->
                                    photo?.delete()
                                    screenState.removeState("report-form")
                                    openReport(reportId, Route.TRACK)
                                }
                            }
                        }
                    }
                    Route.TRACK -> ReportsScreen(
                        account, checkNotNull(current), loadPhoto, reportFilter, { reportFilter = it }, ::goBack,
                        { openReport(it, Route.TRACK) }
                    )
                    Route.EQUIPMENT -> EquipmentScreen(checkNotNull(current).equipment, loadEquipmentPhoto, ::goBack) {
                        selectedItemId = it
                        route = Route.ITEM
                    }
                    Route.ACCOUNT -> SettingsScreen(
                        profile, account.username, onEdit = { route = Route.PROFILE },
                        onAbout = { route = Route.ABOUT },
                        onFeedback = { route = Route.FEEDBACK },
                        onLogout = ::logout
                    )
                    Route.PROFILE -> ProfileEditor(profile, account == Role.STAFF, care.cloudEnabled, busy, ::goBack,
                        refresh = { withContext(Dispatchers.IO) { session.refreshEmail(profile) }.also { profile = it } },
                        save = { value, email ->
                            write("", { session.saveProfile(value, email) }) {
                                val message = if (it.pendingEmail.isBlank()) "Profil tersimpan." else "Profil tersimpan. Email menunggu verifikasi."
                                scope.launch { snackbars.showSnackbar(message) }
                                profile = it
                                route = Route.ACCOUNT
                            }
                        })
                    Route.ABOUT -> AboutScreen(care.cloudEnabled, ::goBack)
                    Route.FEEDBACK -> FeedbackScreen(session, ::goBack)
                    Route.REPORT -> {
                        val record = detail?.takeIf { it.report.id == selectedReportId }
                        if (record == null) Loading() else ReportScreen(
                            account, record, checkNotNull(current).equipment.find { it.id == record.report.equipmentId },
                            busy || refreshing, ::goBack
                        ) { status, note, finalReview, photo ->
                            write("Status laporan diperbarui.", {
                                session.advance(record.report, status, note, finalReview, photo?.readBytes())
                            }) { photo?.delete(); detail = null; loadRetry++ }
                        }
                    }
                    Route.ITEM -> {
                        val data = checkNotNull(current)
                        val item = data.equipment.find { it.id == selectedItemId }
                        if (item == null) {
                            PageHeader("Detail Peralatan", ::goBack)
                            Text("Peralatan tidak ditemukan.", Modifier.padding(20.dp))
                        } else EquipmentDetailScreen(
                            account, item, loadEquipmentPhoto, data.reports.filter { it.equipmentId == item.id }, ::goBack,
                            loadPhoto, { if (!busy) openReport(it, Route.ITEM) }
                        )
                    }
                }
            }
            if (refreshable && current != null) {
                PullToRefreshDefaults.Indicator(
                    state = refreshState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = White,
                    color = Blue
                )
            }
        }
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}
