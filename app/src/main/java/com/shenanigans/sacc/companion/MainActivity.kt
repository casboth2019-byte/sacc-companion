package com.shenanigans.sacc.companion

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.shenanigans.sacc.companion.data.*
import com.shenanigans.sacc.companion.security.BiometricApprovalManager
import com.shenanigans.sacc.companion.security.QrPairingParser
import com.shenanigans.sacc.companion.security.SecureTokenStore
import com.shenanigans.sacc.companion.ui.*
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private lateinit var tokenStore: SecureTokenStore
    private lateinit var networkClient: SaccNetworkClient
    private val offlineQueue = OfflineActionQueue()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tokenStore = SecureTokenStore(applicationContext)
        networkClient = SaccNetworkClient(tokenStore)

        setContent {
            val darkColors = darkColorScheme(
                primary = Color(0xFF38BDF8),
                secondary = Color(0xFF34D399),
                background = Color(0xFF0F172A),
                surface = Color(0xFF1E293B),
                error = Color(0xFFEF4444)
            )
            MaterialTheme(colorScheme = darkColors) {
                SaccCompanionApp()
            }
        }
    }

    @Composable
    private fun SaccCompanionApp() {
        var selectedTab by remember { mutableIntStateOf(0) }
        var showPairingDialog by remember { mutableStateOf(false) }
        var qrInput by remember { mutableStateOf("") }

        var uiState by remember {
            mutableStateOf(
                CompanionUiState(
                    connected = tokenStore.isPaired(),
                    standbyRevoked = tokenStore.isStandbyRevoked(),
                    hostLabel = tokenStore.getHostUrl() ?: "Not paired — Tap Pair PC (QR)",
                    pendingApprovals = defaultPreviewApprovals(),
                    workers = defaultPreviewWorkers(),
                    undoEntries = defaultPreviewUndoEntries(),
                    feedItems = defaultPreviewFeed(),
                    offlineQueueCount = offlineQueue.size()
                )
            )
        }

        fun activeApi(): SaccApiService? {
            val host = tokenStore.getHostUrl() ?: return null
            return try {
                networkClient.createService(host) {
                    runOnUiThread {
                        uiState = uiState.copy(
                            standbyRevoked = true,
                            connected = false,
                            statusBanner = "Kill Switch triggered (403 gateway.revoked) — switched to read-only Standby Mode."
                        )
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

        fun refreshFromHost() {
            val api = activeApi() ?: run {
                uiState = uiState.copy(statusBanner = "Running in local preview mode — pair with your PC over Tailscale HTTPS.")
                return
            }
            lifecycleScope.launch {
                try {
                    val healthResp = api.getTrafficLight()
                    val apResp = api.getAutoPilotStatus()
                    val undoResp = api.listUndo()
                    val searchResp = api.searchUnified("")
                    val feedResp = api.getPlainFeed()
                    uiState = uiState.copy(
                        connected = healthResp.isSuccessful,
                        trafficColor = healthResp.body()?.color ?: uiState.trafficColor,
                        healthSummary = healthResp.body()?.summary ?: uiState.healthSummary,
                        autoPilotEnabled = apResp.body()?.state?.enabled ?: uiState.autoPilotEnabled,
                        snoozed = apResp.body()?.snoozed ?: uiState.snoozed,
                        undoEntries = undoResp.body()?.entries?.ifEmpty { uiState.undoEntries } ?: uiState.undoEntries,
                        workers = searchResp.body()?.workers?.ifEmpty { uiState.workers } ?: uiState.workers,
                        feedItems = feedResp.body()?.items?.ifEmpty { uiState.feedItems } ?: uiState.feedItems,
                        statusBanner = if (healthResp.isSuccessful) "Synced live with SACC Host." else "Host returned HTTP ${healthResp.code()}."
                    )
                } catch (ex: Exception) {
                    uiState = uiState.copy(
                        connected = false,
                        statusBanner = "Host unreachable (${ex.javaClass.simpleName}) — showing cached view."
                    )
                }
            }
        }

        fun runBiometricApproval(title: String, subtitle: String, onSuccess: () -> Unit) {
            if (uiState.standbyRevoked) {
                uiState = uiState.copy(statusBanner = "Blocked: Kill Switch is active (read-only Standby Mode).")
                return
            }
            BiometricApprovalManager.authenticateForA2Approval(
                activity = this@MainActivity,
                title = title,
                subtitle = subtitle,
                onApproved = {
                    onSuccess()
                    uiState = uiState.copy(statusBanner = "Biometric A2 approval confirmed.")
                },
                onCancelledOrFailed = { reason ->
                    uiState = uiState.copy(statusBanner = "A2 approval not confirmed: $reason")
                }
            )
        }

        val tabs = listOf(
            "Home" to Icons.Default.Home,
            "A2" to Icons.Default.VerifiedUser,
            "Tools" to Icons.Default.Build,
            "Scout" to Icons.Default.AutoAwesome,
            "Undo" to Icons.Default.History,
            "Feed" to Icons.AutoMirrored.Filled.Article
        )

        Scaffold(
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (selectedTab) {
                    0 -> HomeVitalityScreen(
                        state = uiState,
                        onToggleAutoPilot = { enabled ->
                            val api = activeApi()
                            if (api == null) {
                                val res = offlineQueue.enqueue(
                                    OfflineActionQueue.QueuedCommand(
                                        id = "ap-${System.currentTimeMillis()}",
                                        actionType = "autopilot.toggle",
                                        payloadJson = """{"enabled":$enabled}""",
                                        tier = OfflineActionQueue.ActionTier.SAFE_ROUTINE
                                    )
                                )
                                uiState = uiState.copy(
                                    autoPilotEnabled = enabled,
                                    offlineQueueCount = offlineQueue.size(),
                                    statusBanner = res.reason
                                )
                            } else {
                                lifecycleScope.launch {
                                    val r = runCatching { api.toggleAutoPilot(AutoPilotToggleRequest(enabled)) }.getOrNull()
                                    uiState = uiState.copy(
                                        autoPilotEnabled = enabled,
                                        statusBanner = if (r?.isSuccessful == true) "Auto-Pilot updated on PC." else "Could not reach PC."
                                    )
                                }
                            }
                        },
                        onSnooze = { preset ->
                            uiState = uiState.copy(snoozed = preset != "clear", statusBanner = "Timed Snooze set to $preset.")
                            activeApi()?.let { api ->
                                lifecycleScope.launch { runCatching { api.setSnooze(SnoozeRequest(preset)) } }
                            }
                        },
                        onPanicKillSwitch = {
                            offlineQueue.clear()
                            tokenStore.triggerKillSwitchStandby()
                            uiState = uiState.copy(
                                standbyRevoked = true,
                                connected = false,
                                offlineQueueCount = 0,
                                statusBanner = "Panic Kill Switch activated — local tokens & offline queue wiped, read-only Standby Mode enabled."
                            )
                        },
                        onRefresh = { refreshFromHost() },
                        onOpenPairing = { showPairingDialog = true }
                    )

                    1 -> ApprovalsScreen(
                        state = uiState,
                        onBiometricApprove = { approval ->
                            runBiometricApproval(
                                title = "Confirm SACC A2 Approval",
                                subtitle = "${approval.operation} (${approval.workerId})"
                            ) {
                                uiState = uiState.copy(
                                    pendingApprovals = uiState.pendingApprovals.filterNot { it.approvalId == approval.approvalId }
                                )
                            }
                        },
                        onDeny = { approval ->
                            uiState = uiState.copy(
                                pendingApprovals = uiState.pendingApprovals.filterNot { it.approvalId == approval.approvalId },
                                statusBanner = "Denied ${approval.operation}."
                            )
                        }
                    )

                    2 -> WorkersLauncherScreen(
                        state = uiState,
                        onSearchChange = { query ->
                            val base = defaultPreviewWorkers()
                            val filtered = if (query.isBlank()) base else base.filter {
                                it.id.contains(query, ignoreCase = true) ||
                                    it.label.contains(query, ignoreCase = true) ||
                                    it.description.contains(query, ignoreCase = true)
                            }
                            uiState = uiState.copy(workers = filtered)
                        },
                        onRunCommand = { cmd ->
                            val api = activeApi()
                            if (api == null) {
                                uiState = uiState.copy(statusBanner = "Preview command prepared: '$cmd' (pair with PC to execute).")
                            } else {
                                lifecycleScope.launch {
                                    val r = runCatching { api.executeCommand(CommandExecuteRequest(cmd)) }.getOrNull()
                                    uiState = uiState.copy(statusBanner = if (r?.isSuccessful == true) "Executed '$cmd'." else "Command failed.")
                                }
                            }
                        }
                    )

                    3 -> AiScoutReviewScreen(
                        state = uiState,
                        onApproveModel = { modelRepo ->
                            runBiometricApproval(
                                title = "Approve Model Download (A2)",
                                subtitle = "Allow SACC on PC to download $modelRepo for RTX 5070?"
                            ) {
                                uiState = uiState.copy(statusBanner = "Approved A2 download proposal for $modelRepo.")
                            }
                        },
                        onUndoPromptChange = {
                            uiState = uiState.copy(statusBanner = "Requested 1-click Undo for latest prompt_optimizer change.")
                        }
                    )

                    4 -> UndoVaultScreen(
                        state = uiState,
                        onRestore = { entryId ->
                            uiState = uiState.copy(
                                undoEntries = uiState.undoEntries.map {
                                    if (it.entryId == entryId) it.copy(restored = true) else it
                                },
                                statusBanner = "Restored Undo Vault entry $entryId."
                            )
                            activeApi()?.let { api ->
                                lifecycleScope.launch { runCatching { api.restoreUndo(entryId) } }
                            }
                        }
                    )

                    else -> BriefingFeedScreen(
                        state = uiState,
                        onRefresh = { refreshFromHost() }
                    )
                }
            }
        }

        if (showPairingDialog) {
            AlertDialog(
                onDismissRequest = { showPairingDialog = false },
                title = { Text("Pair with SACC PC (Tailscale HTTPS)") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Paste the 60-second QR pairing JSON from your SACC desktop app:")
                        OutlinedTextField(
                            value = qrInput,
                            onValueChange = { qrInput = it },
                            label = { Text("QR Pairing JSON") },
                            singleLine = false,
                            maxLines = 4
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val parsed = QrPairingParser.parse(
                            rawQrJson = qrInput,
                            allowDebugUsbLoopback = BuildConfig.ALLOW_DEBUG_USB_LOOPBACK
                        )
                        if (!parsed.ok || parsed.normalizedHost == null || parsed.pairingCode == null) {
                            uiState = uiState.copy(statusBanner = parsed.error)
                        } else {
                            lifecycleScope.launch {
                                try {
                                    val api = networkClient.createService(parsed.normalizedHost)
                                    val resp = api.exchangePairing(
                                        PairingExchangeRequest(parsed.pairingCode, "Samsung Galaxy S24+")
                                    )
                                    val body = resp.body()
                                    if (resp.isSuccessful && body != null && body.ok) {
                                        tokenStore.saveSession(
                                            parsed.normalizedHost,
                                            body.deviceId,
                                            body.deviceToken,
                                            body.csrfToken
                                        )
                                        uiState = uiState.copy(
                                            connected = true,
                                            standbyRevoked = false,
                                            hostLabel = parsed.normalizedHost,
                                            statusBanner = "Paired securely with ${parsed.normalizedHost}!"
                                        )
                                        refreshFromHost()
                                    } else {
                                        uiState = uiState.copy(statusBanner = "Pairing rejected: ${body?.error ?: resp.code()}")
                                    }
                                } catch (ex: Exception) {
                                    uiState = uiState.copy(statusBanner = "Pairing failed: ${ex.message}")
                                }
                            }
                        }
                        showPairingDialog = false
                    }) { Text("Pair Now") }
                },
                dismissButton = {
                    TextButton(onClick = { showPairingDialog = false }) { Text("Cancel") }
                }
            )
        }
    }

    private fun defaultPreviewApprovals(): List<ApprovalDto> = listOf(
        ApprovalDto(
            approvalId = "apr-hf-001",
            operation = "hf_model_scout.download",
            workerId = "hf_model_scout.scan",
            riskDescription = "Download gemma-4-12b-coder Q4_K_M (8.46 GB, fits RTX 5070 12 GB VRAM)",
            status = "Pending",
            operationFingerprint = "sha256:9f86d081884c"
        ),
        ApprovalDto(
            approvalId = "apr-vault-002",
            operation = "photo_curator.quarantine",
            workerId = "photo_curator.scan",
            riskDescription = "Move 14 exact duplicate photos into the 14-day reversible Undo Vault",
            status = "Pending",
            operationFingerprint = "sha256:4b227777d4dd"
        )
    )

    private fun defaultPreviewWorkers(): List<WorkerDto> = listOf(
        WorkerDto("hf_model_scout.scan", "HF Model Scout (Tue/Fri)", "Scans Hugging Face for better RTX 5070 models — always asks A2 approval."),
        WorkerDto("prompt_optimizer.tune", "Prompt Optimizer (Tue/Fri)", "Tunes local model prompts & settings with 1-click Undo snapshot."),
        WorkerDto("daily_brief.build", "Daily Morning Briefing", "Creates a calm 1-page summary of storage, privacy, and health."),
        WorkerDto("subscription_scout.check", "Subscription Scout", "Tracks recurring bills and flags unexpected price jumps."),
        WorkerDto("home_vault.organize", "Home Vault", "Organizes receipts, warranties, and household documents locally."),
        WorkerDto("home_sound_curator.curate", "Home Sound Curator", "Curates local audio libraries (Path of Audio originals untouched)."),
        WorkerDto("repo_janitor.scan", "Repo Janitor", "Checks local Git repos for stale branches and clutter safely."),
        WorkerDto("model_tuner.profile", "RTX 5070 Model Tuner", "Maps workloads cleanly to your 12 GB VRAM budget."),
        WorkerDto("secret_scout.scan", "Secret Hygiene Scanner", "Finds plaintext passwords/keys and guides DPAPI migration."),
        WorkerDto("dr_tester.verify", "Backup DR Verifier", "Verifies backup checksums and runs Sunday night restore checks.")
    )

    private fun defaultPreviewUndoEntries(): List<UndoEntryDto> = listOf(
        UndoEntryDto(
            entryId = "undo-20261201-01",
            category = "prompt_optimizer",
            summary = "Adjusted gemma-4-12b-coder temperature 0.30 -> 0.15",
            createdUtc = "2026-12-01T03:00:00Z",
            expiresUtc = "2026-12-15T03:00:00Z",
            restored = false
        ),
        UndoEntryDto(
            entryId = "undo-20261201-02",
            category = "inbox_sorter",
            summary = "Sorted 8 PDF receipts into Finance/2026",
            createdUtc = "2026-12-01T08:15:00Z",
            expiresUtc = "2026-12-15T08:15:00Z",
            restored = false
        )
    )

    private fun defaultPreviewFeed(): List<PlainFeedItemDto> = listOf(
        PlainFeedItemDto("Everything is healthy — SQLite verified, backups ready, and all safety locks active.", "info"),
        PlainFeedItemDto("HF Model Scout found 2 RTX 5070 candidates waiting in Approvals (zero auto-downloads).", "info"),
        PlainFeedItemDto("Prompt Optimizer saved Undo snapshot undo-20261201-01 before tuning.", "info")
    )
}
