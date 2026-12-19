package com.simplehrm.local

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.simplehrm.local.cloud.ApiResult
import com.simplehrm.local.cloud.CloudApi
import com.simplehrm.local.cloud.CloudDocument
import com.simplehrm.local.cloud.CloudExpiryNotifier
import com.simplehrm.local.cloud.CloudLeaveRequest
import com.simplehrm.local.cloud.CloudSession
import com.simplehrm.local.cloud.CloudStaff
import com.simplehrm.local.cloud.CloudVehicle
import com.simplehrm.local.cloud.SessionStore
import com.simplehrm.local.ui.screens.AdminDocsTab
import com.simplehrm.local.ui.screens.AdminHomeTab
import com.simplehrm.local.ui.screens.AdminRecordsTab
import com.simplehrm.local.ui.screens.AdminStaffTab
import com.simplehrm.local.ui.screens.AdminVehiclesTab
import com.simplehrm.local.ui.screens.AuthScreen
import com.simplehrm.local.ui.screens.ChangePinDialog
import com.simplehrm.local.ui.screens.CloudCompanySettingsDialog
import com.simplehrm.local.ui.screens.DocumentFormDialog
import com.simplehrm.local.ui.screens.LeaveDecisionDialog
import com.simplehrm.local.ui.screens.LeaveRequestDialog
import com.simplehrm.local.ui.screens.PayrollScreen
import com.simplehrm.local.ui.screens.QuickEntryDialog
import com.simplehrm.local.ui.screens.QuickEntryType
import com.simplehrm.local.ui.screens.StaffDocsTab
import com.simplehrm.local.ui.screens.StaffFormDialog
import com.simplehrm.local.ui.screens.StaffHomeTab
import com.simplehrm.local.ui.screens.StaffLeaveTab
import com.simplehrm.local.ui.screens.StaffLoginDialog
import com.simplehrm.local.ui.screens.StaffPayTab
import com.simplehrm.local.ui.screens.VehicleFormDialog
import com.simplehrm.local.ui.theme.SimpleHrmTheme
import com.simplehrm.local.update.AppUpdateHost
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SimpleHrmTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) { SimpleHrmRoot(); AppUpdateHost() }
                }
            }
        }
    }
}

private fun upsertStaff(list: List<CloudStaff>, item: CloudStaff): List<CloudStaff> =
    (list.filterNot { it.id == item.id } + item).sortedWith(compareBy<CloudStaff> { it.isArchived }.thenBy { it.fullName.lowercase() })

private fun upsertVehicle(list: List<CloudVehicle>, item: CloudVehicle): List<CloudVehicle> =
    (list.filterNot { it.id == item.id } + item).sortedWith(compareBy<CloudVehicle> { it.isArchived }.thenBy { it.vehicleName.lowercase() })

private fun upsertDoc(list: List<CloudDocument>, item: CloudDocument): List<CloudDocument> =
    (list.filterNot { it.id == item.id } + item).sortedWith(compareBy<CloudDocument> { it.expiryDate ?: "9999-99-99" }.thenBy { it.title.lowercase() })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleHrmRoot() {
    val context = LocalContext.current
    val store = remember { SessionStore(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var session by remember { mutableStateOf(store.load()) }
    var syncData by remember { mutableStateOf(session?.let { s -> store.loadCache()?.let { CloudApi.parseCachedSync(it, s) } }) }
    var syncing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var adminTab by remember { mutableIntStateOf(0) }
    var staffTab by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var showPayroll by remember { mutableStateOf(false) }
    var staffFormOpen by remember { mutableStateOf(false) }
    var editStaff by remember { mutableStateOf<CloudStaff?>(null) }
    var loginTarget by remember { mutableStateOf<CloudStaff?>(null) }
    var vehicleFormOpen by remember { mutableStateOf(false) }
    var editVehicle by remember { mutableStateOf<CloudVehicle?>(null) }
    var docFormOpen by remember { mutableStateOf(false) }
    var editDoc by remember { mutableStateOf<CloudDocument?>(null) }
    var quickEntry by remember { mutableStateOf<Pair<QuickEntryType, CloudStaff>?>(null) }
    var decisionTarget by remember { mutableStateOf<CloudLeaveRequest?>(null) }
    var leaveOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var changePinOpen by remember { mutableStateOf(false) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CloudExpiryNotifier.schedule(context, replace = false)
    }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }
    fun doSignOutLocal(msg: String? = null) {
        store.clear(); session = null; syncData = null; loadError = null; adminTab = 0; staffTab = 0; showPayroll = false
        if (msg != null) toast(msg)
    }
    fun refresh(target: CloudSession, silent: Boolean = false) {
        if (syncing && !silent) return
        if (!silent) { syncing = true; loadError = null }
        scope.launch {
            when (val r = CloudApi.sync(target)) {
                is ApiResult.Ok -> {
                    val (d, raw) = r.data
                    store.save(d.user); store.saveCache(raw); session = d.user; syncData = d
                }
                is ApiResult.Err -> {
                    if (r.code == 401) doSignOutLocal("Session expired. Please sign in again.")
                    else if (!silent) { loadError = r.message; toast(r.message) }
                }
            }
            if (!silent) syncing = false
        }
    }

    LaunchedEffect(session?.token) {
        val ses = session ?: return@LaunchedEffect
        refresh(ses)
        CloudExpiryNotifier.schedule(context, replace = false)
        if (Build.VERSION.SDK_INT >= 33 && !CloudExpiryNotifier.hasPermission(context)) {
            val prefs = context.getSharedPreferences(CloudExpiryNotifier.PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean("perm_asked", false)) {
                prefs.edit().putBoolean("perm_asked", true).apply()
                notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val cur = session
    if (cur == null) {
        Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { pad ->
            Box(Modifier.fillMaxSize().padding(pad).imePadding()) {
                AuthScreen(onAuthenticated = { newSession, _ -> store.save(newSession); session = newSession; toast("Signed in!") })
            }
        }
        return
    }
    val isAdmin = cur.isAdmin
    val data = syncData
    if (showPayroll && isAdmin && data != null) {
        PayrollScreen(data, { showPayroll = false }) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(data?.company?.companyName ?: "Simple HRM", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (isAdmin) "Admin • ${cur.companyCode}" else "Team • ${cur.displayName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { refresh(cur) }, enabled = !syncing) { Icon(Icons.Default.Refresh, contentDescription = "Sync") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Menu") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (isAdmin && data != null) {
                                DropdownMenuItem(text = { Text("Payroll Sheet") }, onClick = { menuOpen = false; showPayroll = true })
                                DropdownMenuItem(text = { Text("Company Settings") }, onClick = { menuOpen = false; settingsOpen = true })
                            }
                            DropdownMenuItem(text = { Text("Check Expiry Alerts") }, onClick = {
                                menuOpen = false
                                if (Build.VERSION.SDK_INT >= 33 && !CloudExpiryNotifier.hasPermission(context)) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                                else scope.launch { toast(CloudExpiryNotifier.checkAndNotify(context, force = true, dataOverride = data, sendSampleIfEmpty = true)) }
                            })
                            DropdownMenuItem(text = { Text("Change PIN / Password") }, onClick = { menuOpen = false; changePinOpen = true })
                            DropdownMenuItem(text = { Text("Sign Out") }, onClick = { menuOpen = false; scope.launch { CloudApi.logout(cur.token); doSignOutLocal("Signed out.") } })
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                if (isAdmin) {
                    NavigationBarItem(adminTab == 0, { adminTab = 0 }, { Icon(Icons.Default.Home, null) }, label = { Text("Home") })
                    NavigationBarItem(adminTab == 1, { adminTab = 1 }, { Icon(Icons.Default.Person, null) }, label = { Text("Team") })
                    NavigationBarItem(adminTab == 2, { adminTab = 2 }, { Icon(Icons.Default.Build, null) }, label = { Text("Vehicles") })
                    NavigationBarItem(adminTab == 3, { adminTab = 3 }, { Icon(Icons.Default.Info, null) }, label = { Text("Docs") })
                    NavigationBarItem(adminTab == 4, { adminTab = 4 }, { Icon(Icons.Default.DateRange, null) }, label = { Text("Records") })
                } else {
                    NavigationBarItem(staffTab == 0, { staffTab = 0 }, { Icon(Icons.Default.Person, null) }, label = { Text("Profile") })
                    NavigationBarItem(staffTab == 1, { staffTab = 1 }, { Icon(Icons.Default.Info, null) }, label = { Text("Docs") })
                    NavigationBarItem(staffTab == 2, { staffTab = 2 }, { Icon(Icons.Default.DateRange, null) }, label = { Text("Leave") })
                    NavigationBarItem(staffTab == 3, { staffTab = 3 }, { Icon(Icons.Default.Home, null) }, label = { Text("Pay/OT") })
                }
            }
        },
        floatingActionButton = {
            if (data != null && isAdmin && adminTab in 1..3) {
                FloatingActionButton(onClick = {
                    when (adminTab) { 1 -> { editStaff = null; staffFormOpen = true }; 2 -> { editVehicle = null; vehicleFormOpen = true }; 3 -> { editDoc = null; docFormOpen = true } }
                }) { Icon(Icons.Default.Add, contentDescription = "Add") }
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).imePadding()) {
            if (data == null) {
                Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (syncing) CircularProgressIndicator() else { Text(loadError ?: "Syncing data..."); TextButton(onClick = { refresh(cur) }) { Text("Retry") } }
                }
            } else if (isAdmin) {
                when (adminTab) {
                    0 -> AdminHomeTab(data, ::toast, { editStaff = null; staffFormOpen = true }, { editVehicle = null; vehicleFormOpen = true }, { editDoc = null; docFormOpen = true }, { decisionTarget = it }, { showPayroll = true })
                    1 -> AdminStaffTab(data, { editStaff = it; staffFormOpen = true }, { loginTarget = it }, { t, s -> quickEntry = t to s })
                    2 -> AdminVehiclesTab(data) { editVehicle = it; vehicleFormOpen = true }
                    3 -> AdminDocsTab(data) { editDoc = it; docFormOpen = true }
                    else -> AdminRecordsTab(data, { decisionTarget = it }, { t, s -> quickEntry = t to s })
                }
            } else {
                when (staffTab) { 0 -> StaffHomeTab(data) { leaveOpen = true }; 1 -> StaffDocsTab(data); 2 -> StaffLeaveTab(data) { leaveOpen = true }; else -> StaffPayTab(data) }
            }
        }
    }
    if (staffFormOpen && data != null) StaffFormDialog(editStaff, data.staff, store, data.company.currencyCode, cur.token, { staffFormOpen = false }) { saved ->
        staffFormOpen = false; syncData = data.copy(staff = upsertStaff(data.staff, saved)); toast("Team member saved (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    }
    loginTarget?.let { st -> StaffLoginDialog(st, cur.companyCode, cur.token, { loginTarget = null }) { id, lid, act ->
        loginTarget = null; data?.let { d -> syncData = d.copy(staff = d.staff.map { if (it.id == id) it.copy(loginIdentifier = lid, loginActive = act) else it }) }; toast("Login saved (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    } }
    if (vehicleFormOpen && data != null) VehicleFormDialog(editVehicle, data.staff, cur.token, { vehicleFormOpen = false }) { saved ->
        vehicleFormOpen = false; syncData = data.copy(vehicles = upsertVehicle(data.vehicles, saved)); toast("Vehicle saved (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    }
    if (docFormOpen && data != null) DocumentFormDialog(editDoc, data.staff, data.vehicles, cur.token, { docFormOpen = false }) { saved, delId ->
        docFormOpen = false; val upd = when { delId != null -> data.documents.filterNot { it.id == delId }; saved != null -> upsertDoc(data.documents, saved); else -> data.documents }
        syncData = data.copy(documents = upd); toast((if (delId != null) "Document deleted" else "Document saved") + " (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    }
    quickEntry?.let { (t, st) -> if (data != null) QuickEntryDialog(t, st, data.company.currencyCode, cur.token, { quickEntry = null }) { v, a, o ->
        quickEntry = null; syncData = when { v != null -> data.copy(vacations = listOf(v) + data.vacations); a != null -> data.copy(advances = listOf(a) + data.advances); o != null -> data.copy(overtime = listOf(o) + data.overtime); else -> data }
        toast("Entry added (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    } }
    decisionTarget?.let { req -> if (data != null) LeaveDecisionDialog(req, data.staff.firstOrNull { it.id == req.staffId }?.fullName ?: "Team member", cur.token, { decisionTarget = null }) { upd ->
        decisionTarget = null; syncData = data.copy(leaveRequests = data.leaveRequests.map { if (it.id == upd.id) upd else it }); toast("Decision saved (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    } }
    if (leaveOpen) LeaveRequestDialog(cur.token, { leaveOpen = false }) { saved ->
        leaveOpen = false; data?.let { syncData = it.copy(leaveRequests = listOf(saved) + it.leaveRequests) }; toast("Leave requested (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    }
    if (settingsOpen && data != null) CloudCompanySettingsDialog(data.company, cur.token, { settingsOpen = false }, { upd ->
        settingsOpen = false; syncData = data.copy(company = upd); CloudExpiryNotifier.schedule(context, replace = true); toast("Settings saved (${CloudApi.lastLatencyMs} ms)"); refresh(cur, true)
    }, { settingsOpen = false; doSignOutLocal("Company account deleted.") })
    if (changePinOpen) ChangePinDialog(cur.token, { changePinOpen = false }) { changePinOpen = false; toast("PIN updated") }
}
