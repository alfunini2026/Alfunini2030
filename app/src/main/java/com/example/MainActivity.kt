package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.*
import com.example.ui.screens.*
import com.example.ui.theme.AlFoniniTheme
import com.example.viewmodel.AgencyViewModel
import com.example.viewmodel.HoneyViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AgencyTab(
    val labelAr: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("الرئيسية", Icons.Filled.Home, Icons.Outlined.Home),
    PILGRIMS("الحجاج", Icons.Filled.Badge, Icons.Outlined.Badge),
    OPERATIONS("العمليات", Icons.Filled.FlightTakeoff, Icons.Outlined.FlightTakeoff),
    FINANCE("المالية", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    HONEY("العسل", Icons.Filled.Storefront, Icons.Outlined.Storefront),
    REPORTS("التقارير", Icons.Filled.Assessment, Icons.Outlined.Assessment)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AlFoniniTheme {
                AgencyRoot()
            }
        }
    }
}

@Composable
private fun AgencyRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AgencyAppShell(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AgencyAppShell(currentUserId: String) {
    val agencyViewModel: AgencyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val outbox = OfflineOutboxStore(app)
                val repo = AgencyRepository(db, outbox)
                AgencyViewModel(repo, outbox, currentUserId)
            }
        }
    )
    val honeyViewModel: HoneyViewModel = viewModel(
        key = "honey_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val outbox = OfflineOutboxStore(app)
                HoneyViewModel(HoneyRepository(db, outbox), currentUserId)
            }
        }
    )

    val uiState by agencyViewModel.uiState.collectAsStateWithLifecycle()
    val selectedScope by agencyViewModel.selectedScope.collectAsStateWithLifecycle()
    val isOnline by agencyViewModel.isOnline.collectAsStateWithLifecycle()
    val outboxItems by agencyViewModel.outboxItems.collectAsStateWithLifecycle()
    val feedback by agencyViewModel.feedbackMessage.collectAsStateWithLifecycle()
    val isBusy by agencyViewModel.isBusy.collectAsStateWithLifecycle()
    val isSessionLocked by agencyViewModel.isSessionLocked.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AgencyTab.HOME) }
    var pilgrimsSubTab by remember { mutableIntStateOf(0) }
    var operationsSubTab by remember { mutableIntStateOf(0) }
    var financeSubTab by remember { mutableIntStateOf(0) }
    var reportsSubTab by remember { mutableIntStateOf(0) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        agencyViewModel.clearFeedback()
    }

    BackHandler(enabled = currentTab != AgencyTab.HOME) {
        currentTab = AgencyTab.HOME
    }

    val pendingOutboxCount = outboxItems.count { it.status == OutboxStatus.PENDING }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !isSessionLocked) {
                    NavigationBar(
                        tonalElevation = 3.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AgencyTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.labelAr
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.labelAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isSessionLocked) {
                    NavigationRail {
                        Spacer(modifier = Modifier.height(12.dp))
                        AgencyTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.labelAr
                                    )
                                },
                                label = { Text(tab.labelAr, maxLines = 1) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (val state = uiState) {
                        is UiState.Loading -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator()
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("جاري تحميل بيانات الوكالة والمزامنة...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        is UiState.Error -> {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(state.message, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        is UiState.Success -> {
                            val data = state.data
                            if (isSessionLocked) {
                                StaffLoginGateScreen(
                                    data = data,
                                    isBusy = isBusy,
                                    viewModel = agencyViewModel
                                )
                            } else when (currentTab) {
                                AgencyTab.HOME -> HomeScreen(
                                    data = data,
                                    selectedScope = selectedScope,
                                    isOnline = isOnline,
                                    pendingOutboxCount = pendingOutboxCount,
                                    viewModel = agencyViewModel,
                                    onNavigateToPilgrims = { pilgrimsSubTab = it; currentTab = AgencyTab.PILGRIMS },
                                    onNavigateToOperations = { operationsSubTab = it; currentTab = AgencyTab.OPERATIONS },
                                    onNavigateToFinance = { financeSubTab = it; currentTab = AgencyTab.FINANCE },
                                    onNavigateToReports = { reportsSubTab = it; currentTab = AgencyTab.REPORTS },
                                    onNavigateToHoney = { currentTab = AgencyTab.HONEY }
                                )
                                AgencyTab.PILGRIMS -> PilgrimsScreen(
                                    data = data,
                                    initialSubTab = pilgrimsSubTab,
                                    viewModel = agencyViewModel
                                )
                                AgencyTab.OPERATIONS -> OperationsScreen(
                                    data = data,
                                    initialSubTab = operationsSubTab,
                                    selectedScope = selectedScope,
                                    viewModel = agencyViewModel,
                                    onJumpToReceipt = { financeSubTab = 0; currentTab = AgencyTab.FINANCE }
                                )
                                AgencyTab.FINANCE -> FinanceScreen(
                                    data = data,
                                    initialSubTab = financeSubTab,
                                    viewModel = agencyViewModel
                                )
                                AgencyTab.HONEY -> HoneyStoreScreen(
                                    agencySettings = data.settings,
                                    honeyViewModel = honeyViewModel
                                )
                                AgencyTab.REPORTS -> ReportsAndSettingsScreen(
                                    data = data,
                                    selectedScope = selectedScope,
                                    initialSubTab = reportsSubTab,
                                    isOnline = isOnline,
                                    outboxItems = outboxItems,
                                    viewModel = agencyViewModel
                                )
                            }
                        }
                    }

                    if (isBusy) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                        )
                    }
                }
            }
        }
    }
}
