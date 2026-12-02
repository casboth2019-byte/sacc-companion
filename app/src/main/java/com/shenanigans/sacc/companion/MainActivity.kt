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
        WorkerDto("inventory.backup-dry-run", "Sample Inventory (dry run)", "Hash the bundled synthetic fixture and preview a zero-copy backup."),
        WorkerDto("development.sandbox-fixture", "Development Sandbox (AppContainer)", "Run the isolated Windows AppContainer converter repair and independent reviewer."),
        WorkerDto("benchmark.replay", "Benchmark Replay (offline)", "Deterministically replay committed Granite benchmark scores offline."),
        WorkerDto("records.synthetic-timeline", "Records Timeline (synthetic)", "Build the local SQLite and HTML timeline from synthetic CSV exports."),
        WorkerDto("diagnostics.windows-readonly", "Windows Diagnostics (read-only)", "Capture read-only Windows host metrics and sample dry-run inventory."),
        WorkerDto("knowledge.fixture-guide", "Knowledge Study Guide (local FTS)", "Index approved local Markdown fixtures and generate a source-linked study guide."),
        WorkerDto("monitor.offline-feed", "Source Monitor (offline RSS)", "Run the offline synthetic RSS monitor with zero external network calls."),
        WorkerDto("montage.synthetic-demo", "Media Montage (synthetic FFmpeg)", "Build and decode-verify the synthetic two-clip montage with captions."),
        WorkerDto("media.speech-controls", "Speech Controls (synthetic audio)", "Run offline synthetic audio controls and provenance checks."),
        WorkerDto("retrieval.semantic-index", "Semantic Retrieval Index (local)", "Incrementally index local repo chunks for surgical line-range retrieval."),
        WorkerDto("quality.static-audit", "Static Security Audit (local)", "Scan repository source files for unsafe execution, secret leaks, and SQL/policy defects."),
        WorkerDto("docintel.extract", "Document Intelligence (local)", "Extract structured fields, tables, dates, amounts, and action items with line-level SHA-256 provenance."),
        WorkerDto("vault.hygiene", "Vault Storage Hygiene (read-only)", "Detect exact SHA-256 duplicates, broken manifests, and orphaned partials with A2-gated quarantine plan."),
        WorkerDto("gitops.audit", "GitOps Repo & SBOM Auditor (read-only)", "Generate semantic changelog, CycloneDX SBOM, and secret/conflict hygiene report without modifying source."),
        WorkerDto("workflow_miner.discover", "Activity & Automation Miner (privacy-first)", "Mine local SACC history and opt-in activity logs to suggest allowlisted automations & DAG workflows."),
        WorkerDto("finance_vault.ledger", "Receipts & Expense Organizer (local SQLite)", "Parse local CSV/text receipts into a private SQLite ledger, flag duplicate charges, and export HTML summary."),
        WorkerDto("photo_curator.plan", "Photo & Video Library Curator (A2 dry-run)", "Find exact duplicate and tiny/corrupt media candidates with a reversible A2-gated cleanup plan."),
        WorkerDto("voice_notes.distill", "Meeting & Voice-Memo Distiller (offline)", "Extract decisions and action items from authorized local transcripts into clean Markdown."),
        WorkerDto("inbox_sorter.plan", "Downloads & Desktop Auto-Sorter (A2 dry-run)", "Categorize files by type into a reversible dry-run folder plan with Undo manifest."),
        WorkerDto("net_guardian.readonly", "Home Network & Device Health Watcher", "Read-only local device inventory flagging offline expected devices and unknown MACs."),
        WorkerDto("secret_scout.scan", "Password & Secret Hygiene Scanner", "Scan local files for plaintext API keys or passwords with automatic redaction and DPAPI guidance."),
        WorkerDto("update_advisor.check", "Software & Driver Update Advisor (read-only)", "Report local Python, OS, and NVIDIA driver versions without downloading or installing."),
        WorkerDto("read_later.digest", "Offline Article & PDF Digest", "Strip clutter from local saved HTML/Markdown articles into concise offline takeaways."),
        WorkerDto("daily_brief.build", "Daily Morning Briefing Builder", "Generate a calm 1-page HTML/Markdown briefing of storage, privacy, and safety status."),
        WorkerDto("dr_tester.verify", "External Backup & DR Tester", "Verify SHA-256 checksums on backup folders and run a sandboxed dry-run restore drill."),
        WorkerDto("subscription_scout.check", "Bill & Subscription Watchdog", "Flag upcoming renewals, price hikes, and forgotten subscriptions locally."),
        WorkerDto("home_vault.check", "Warranty & Insurance Keeper", "Track appliance manuals, warranties, and expiring policies locally."),
        WorkerDto("home_sound_curator.tune", "Home-Audio Context Agent", "Distinguish routine household noises and recommend quiet hours (isolated copies only)."),
        WorkerDto("life_tracker.rollover", "Personal Errand & Follow-Up Assistant", "Track overdue personal tasks and roll them into tomorrow's morning briefing."),
        WorkerDto("privacy_scheduler.eval", "Family & Guest Privacy Scheduler", "Evaluate scheduled indoor privacy pause windows (zero biometrics)."),
        WorkerDto("repo_janitor.scan", "Overnight Repo Janitor (worktree-safe)", "Scan Python files for whitespace/syntax hygiene without mutating main."),
        WorkerDto("test_builder.draft", "Auto-Test & Bug Reproducer", "Draft a minimal reproduction unit test template for reported failures."),
        WorkerDto("model_tuner.rank", "Local Model Benchmarker & Auto-Tuner", "Rank installed RTX 5070 models within the 12 GB VRAM budget."),
        WorkerDto("dep_scout.audit", "Dependency & Breaking-Change Scout", "Read-only inventory of .NET package references across projects."),
        WorkerDto("context_weaver.handoff", "Session Context & Handoff Weaver", "Build an end-of-day handoff summary for instant next-morning pickup."),
        WorkerDto("hf_model_scout.scan", "Hugging Face Model Scout (Twice-Weekly)", "Find newer RTX 5070-compatible open-weight models and ask A2 approval before downloading."),
        WorkerDto("prompt_optimizer.tune", "System Prompt & Performance Optimizer (Twice-Weekly)", "Benchmark and propose reversible prompt/temperature/context optimizations for local models.")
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
