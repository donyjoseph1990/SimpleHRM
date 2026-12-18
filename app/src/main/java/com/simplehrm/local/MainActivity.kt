package com.simplehrm.local

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.simplehrm.local.data.local.AppDatabase
import com.simplehrm.local.data.local.CompanyProfileEntity
import com.simplehrm.local.data.local.DocumentOwnerType
import com.simplehrm.local.ui.theme.SimpleHrmTheme
import com.simplehrm.local.ui.theme.StatusColors
import com.simplehrm.local.update.AppUpdateHost
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.IconButton
import androidx.compose.runtime.rememberCoroutineScope
import com.simplehrm.local.ui.screens.CompanySettingsDialog
import com.simplehrm.local.worker.ExpiryNotificationWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class HrmTab(
    val routeKey: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Outlined.Home),
    STAFF("staff", "Staff", Icons.Outlined.Badge),
    VEHICLES("vehicles", "Vehicles", Icons.Outlined.DirectionsCar),
    DOCS("docs", "Docs", Icons.Outlined.Description)
}

class MainActivity : ComponentActivity() {

    private var requestedTab by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        requestedTab = intent?.getStringExtra(ExpiryNotificationWorker.EXTRA_OPEN_TAB)

        val db = AppDatabase.getInstance(this)
        ExpiryNotificationWorker.createNotificationChannel(this)

        lifecycleScope.launch(Dispatchers.IO) {
            db.companyProfileDao().insertIfMissing(CompanyProfileEntity())
            val profile = db.companyProfileDao().getProfile() ?: CompanyProfileEntity()
            ExpiryNotificationWorker.scheduleDailyCheck(
                context = this@MainActivity,
                hour = profile.notificationHour,
                minute = profile.notificationMinute
            )
            ExpiryNotificationWorker.runImmediateCheck(this@MainActivity)
        }

        setContent {
            SimpleHrmTheme {
                AppUpdateHost()
                SimpleHrmApp(
                    db = db,
                    requestedTab = requestedTab,
                    onRequestedTabHandled = { requestedTab = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTab = intent.getStringExtra(ExpiryNotificationWorker.EXTRA_OPEN_TAB)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleHrmApp(
    db: AppDatabase,
    requestedTab: String?,
    onRequestedTabHandled: () -> Unit
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }

    var selectedTabKey by rememberSaveable { mutableStateOf(HrmTab.HOME.routeKey) }
    var askedPermissionOnce by rememberSaveable { mutableStateOf(false) }
    var notificationsEnabled by remember {
        mutableStateOf(ExpiryNotificationWorker.canPostNotifications(context))
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        notificationsEnabled = ExpiryNotificationWorker.canPostNotifications(context)
        if (notificationsEnabled) {
            ExpiryNotificationWorker.runImmediateCheck(context)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationsEnabled &&
            !askedPermissionOnce
        ) {
            askedPermissionOnce = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab == HrmTab.DOCS.routeKey) {
            selectedTabKey = HrmTab.DOCS.routeKey
            onRequestedTabHandled()
        }
    }

    val profileFlow = remember(db) { db.companyProfileDao().observeProfile() }
    val activeStaffFlow = remember(db) { db.staffDao().observeActiveStaff() }
    val activeVehiclesFlow = remember(db) { db.vehicleDao().observeActiveVehicles() }
    val allDocumentsFlow = remember(db) { db.documentDao().observeAllDocuments() }
    val expiringDocsFlow = remember(db, today) {
        db.documentDao().observeExpiringUpTo(today.plusDays(7))
    }
    val onVacationFlow = remember(db, today) {
        db.vacationDao().observeCurrentlyOnVacation(today)
    }

    val profile by profileFlow.collectAsStateWithLifecycle(initialValue = null)
    val settingsScope = rememberCoroutineScope()
    var showCompanySettings by remember { mutableStateOf(false) }
    if (showCompanySettings) {
        CompanySettingsDialog(
            currentProfile = profile ?: CompanyProfileEntity(),
            onDismiss = { showCompanySettings = false },
            onSave = { updated ->
                showCompanySettings = false
                settingsScope.launch(Dispatchers.IO) {
                    db.companyProfileDao().upsert(updated)
                    ExpiryNotificationWorker.scheduleDailyCheck(
                        context = context.applicationContext,
                        hour = updated.notificationHour,
                        minute = updated.notificationMinute
                    )
                }
            }
        )
    }
    val activeStaff by activeStaffFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeVehicles by activeVehiclesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val allDocuments by allDocumentsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val expiringDocs by expiringDocsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val onVacationList by onVacationFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val activeStaffIds = remember(activeStaff) { activeStaff.map { it.id }.toSet() }
    val activeVehicleIds = remember(activeVehicles) { activeVehicles.map { it.id }.toSet() }

    val onVacationCount = remember(onVacationList, activeStaffIds) {
        onVacationList
            .map { it.staffId }
            .filter { it in activeStaffIds }
            .distinct()
            .size
    }

    val activeExpiringCount = remember(expiringDocs, activeStaffIds, activeVehicleIds) {
        expiringDocs.count { doc ->
            when (doc.ownerType) {
                DocumentOwnerType.COMPANY -> true
                DocumentOwnerType.STAFF -> doc.ownerId in activeStaffIds
                DocumentOwnerType.VEHICLE -> doc.ownerId in activeVehicleIds
            }
        }
    }

    val selectedTab = HrmTab.entries.firstOrNull { it.routeKey == selectedTabKey } ?: HrmTab.HOME
    val companyName = profile?.companyName?.takeIf { it.isNotBlank() } ?: "Simple HRM"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedTab == HrmTab.HOME) companyName else selectedTab.label,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        if (selectedTab == HrmTab.HOME) {
                            Text(
                                text = "Local HRM • Offline • v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                    actions = {
                        IconButton(onClick = { showCompanySettings = true }) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Company Settings"
                            )
                        }
                    },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                HrmTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selectedTab,
                        onClick = { selectedTabKey = tab.routeKey },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            HrmTab.HOME -> HomeOverview(
                contentPadding = innerPadding,
                activeStaffCount = activeStaff.size,
                onVacationCount = onVacationCount,
                vehicleCount = activeVehicles.size,
                expiringCount = activeExpiringCount,
                totalDocsCount = allDocuments.size,
                notificationsEnabled = notificationsEnabled,
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
            HrmTab.STAFF -> PlaceholderSection(
                contentPadding = innerPadding,
                icon = Icons.Outlined.Badge,
                title = "Staff Directory",
                subtitle = "${activeStaff.size} active staff • Designations, vacation dates, advances, daily wage and self-view will be added next."
            )
            HrmTab.VEHICLES -> PlaceholderSection(
                contentPadding = innerPadding,
                icon = Icons.Outlined.DirectionsCar,
                title = "Company Vehicles",
                subtitle = "${activeVehicles.size} active vehicles • Vehicle details, assigned staff and document expiry tracking will be added next."
            )
            HrmTab.DOCS -> PlaceholderSection(
                contentPadding = innerPadding,
                icon = Icons.Outlined.Description,
                title = "Documents",
                subtitle = "${allDocuments.size} saved document(s) • Company, vehicle and staff files with 7-day and expiry-date alerts will be added next."
            )
        }
    }
}

@Composable
private fun HomeOverview(
    contentPadding: PaddingValues,
    activeStaffCount: Int,
    onVacationCount: Int,
    vehicleCount: Int,
    expiringCount: Int,
    totalDocsCount: Int,
    notificationsEnabled: Boolean,
    onRequestNotifications: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!notificationsEnabled) {
            item {
                Card(
                    onClick = onRequestNotifications,
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusColors.SoonBg),
                    border = BorderStroke(1.dp, StatusColors.SoonText.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = StatusColors.SoonText,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Expiry Alerts Disabled",
                                style = MaterialTheme.typography.titleMedium,
                                color = StatusColors.SoonText
                            )
                            Text(
                                text = "Tap to allow notifications for 7-day and expiry-date reminders.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusColors.SoonText
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Expiring Within 7 Days",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = expiringCount.toString(),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (expiringCount > 0) StatusColors.UrgentBg else StatusColors.OkBg
                        ) {
                            Text(
                                text = if (expiringCount > 0) "Action needed" else "All clear",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (expiringCount > 0) StatusColors.UrgentText else StatusColors.OkText,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = "$totalDocsCount total document(s) saved locally.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Active Staff",
                    value = activeStaffCount.toString()
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "On Vacation",
                    value = onVacationCount.toString()
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Vehicles",
                    value = vehicleCount.toString()
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Weekly Off",
                    value = "Friday"
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Base Engine Ready",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Offline Room database, Friday weekly-off payroll engine (OT currently off), and daily expiry worker are wired.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}

@Composable
private fun PlaceholderSection(
    contentPadding: PaddingValues,
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
