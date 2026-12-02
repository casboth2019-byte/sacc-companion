package com.shenanigans.sacc.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shenanigans.sacc.companion.data.*

data class CompanionUiState(
    val connected: Boolean = false,
    val standbyRevoked: Boolean = false,
    val hostLabel: String = "Not paired (Demo Preview)",
    val trafficColor: String = "green",
    val healthSummary: String = "Everything is healthy — database verified, backups ready, and all safety locks active.",
    val vramUsedGb: Double = 7.9,
    val vramTotalGb: Double = 12.0,
    val gpuTempC: Int = 54,
    val autoPilotEnabled: Boolean = false,
    val snoozed: Boolean = false,
    val pendingApprovals: List<ApprovalDto> = emptyList(),
    val workers: List<WorkerDto> = emptyList(),
    val undoEntries: List<UndoEntryDto> = emptyList(),
    val feedItems: List<PlainFeedItemDto> = emptyList(),
    val statusBanner: String? = null,
    val offlineQueueCount: Int = 0
)

@Composable
fun HomeVitalityScreen(
    state: CompanionUiState,
    onToggleAutoPilot: (Boolean) -> Unit,
    onSnooze: (String) -> Unit,
    onPanicKillSwitch: () -> Unit,
    onRefresh: () -> Unit,
    onOpenPairing: () -> Unit
) {
    val dotColor = when (state.trafficColor.lowercase()) {
        "red" -> Color(0xFFEF4444)
        "yellow" -> Color(0xFFF59E0B)
        else -> Color(0xFF22C55E)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.standbyRevoked) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF7F1D1D))
                ) {
                    Text(
                        "Kill Switch Active — Read-Only Standby Mode",
                        modifier = Modifier.padding(16.dp),
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        state.statusBanner?.let { banner ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(banner, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.size(16.dp).clip(CircleShape).background(dotColor))
                    Column {
                        Text("SACC System Health", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(state.healthSummary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("RTX 5070 Vitality", fontWeight = FontWeight.Bold)
                    Text("VRAM: ${state.vramUsedGb} / ${state.vramTotalGb} GB")
                    Text("GPU Temp: ${state.gpuTempC}°C")
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Pilot (14-Day Undo)", fontWeight = FontWeight.Bold)
                        Text(
                            if (state.autoPilotEnabled) "Active with RTX 5070 idle guard" else "Paused — manual mode",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = state.autoPilotEnabled,
                        enabled = !state.standbyRevoked,
                        onCheckedChange = onToggleAutoPilot
                    )
                }
            }
        }

        item {
            Text("Timed Snooze", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(modifier = Modifier.weight(1f), enabled = !state.standbyRevoked, onClick = { onSnooze("30m") }) {
                    Text("30m", maxLines = 1)
                }
                OutlinedButton(modifier = Modifier.weight(1f), enabled = !state.standbyRevoked, onClick = { onSnooze("2h") }) {
                    Text("2h", maxLines = 1)
                }
                OutlinedButton(modifier = Modifier.weight(1f), enabled = !state.standbyRevoked, onClick = { onSnooze("tomorrow") }) {
                    Text("1 Day", maxLines = 1)
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(modifier = Modifier.weight(1f), onClick = onRefresh) {
                    Text("Refresh", maxLines = 1)
                }
                Button(modifier = Modifier.weight(1f), onClick = onOpenPairing) {
                    Text("Pair PC (QR)", maxLines = 1)
                }
            }
        }

        item {
            Button(
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                onClick = onPanicKillSwitch
            ) {
                Text("Panic Kill Switch (Revoke Now)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ApprovalsScreen(
    state: CompanionUiState,
    onBiometricApprove: (ApprovalDto) -> Unit,
    onDeny: (ApprovalDto) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Pending A2 Approvals", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
        items(state.pendingApprovals) { approval ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(approval.operation, fontWeight = FontWeight.Bold)
                    Text("Worker: ${approval.workerId}", style = MaterialTheme.typography.bodySmall)
                    Text(approval.riskDescription, style = MaterialTheme.typography.bodyMedium)
                    Text("Fingerprint: ${approval.operationFingerprint}", style = MaterialTheme.typography.labelSmall)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.standbyRevoked,
                        onClick = { onBiometricApprove(approval) }
                    ) {
                        Text("Approve (Biometric)")
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.standbyRevoked,
                        onClick = { onDeny(approval) }
                    ) {
                        Text("Deny")
                    }
                }
            }
        }
    }
}

@Composable
fun WorkersLauncherScreen(
    state: CompanionUiState,
    onSearchChange: (String) -> Unit,
    onRunCommand: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onSearchChange(it)
            },
            label = { Text("Search 37 Local Agents / Ctrl+K") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.standbyRevoked && query.isNotBlank(),
            onClick = { onRunCommand(query) }
        ) {
            Text("Run Command")
        }
        Text("${state.workers.size} Local Agents", fontWeight = FontWeight.Bold)
        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.workers) { worker ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(worker.label, fontWeight = FontWeight.SemiBold)
                        Text(worker.id, style = MaterialTheme.typography.labelSmall)
                        Text(worker.description, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun AiScoutReviewScreen(
    state: CompanionUiState,
    onApproveModel: (String) -> Unit,
    onUndoPromptChange: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A5F)), modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Twice-Weekly Schedule: Tuesdays & Fridays 3:00 AM",
                    modifier = Modifier.padding(12.dp),
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Hugging Face Model Scout (hf_model_scout)", fontWeight = FontWeight.Bold)
                    Text("Candidate: gemma-4-12b-coder Q4_K_M (8.46 GB — fits RTX 5070 12 GB VRAM). Never auto-downloads without your biometric A2 approval.")
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.standbyRevoked,
                        onClick = { onApproveModel("gemma-4-12b-coder-Q4_K_M") }
                    ) {
                        Text("Approve Download (Biometric)")
                    }
                }
            }
        }
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Prompt & Settings Optimizer (prompt_optimizer)", fontWeight = FontWeight.Bold)
                    Text("Tunes local model prompts & temperature with a 1-click Undo snapshot.")
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.standbyRevoked,
                        onClick = onUndoPromptChange
                    ) {
                        Text("Undo Last Prompt Tune")
                    }
                }
            }
        }
    }
}

@Composable
fun UndoVaultScreen(
    state: CompanionUiState,
    onRestore: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("14-Day Reversible Undo Vault", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
        items(state.undoEntries) { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.summary, fontWeight = FontWeight.SemiBold)
                    Text("${entry.category} • ${entry.entryId}", style = MaterialTheme.typography.bodySmall)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !entry.restored && !state.standbyRevoked,
                        onClick = { onRestore(entry.entryId) }
                    ) {
                        Text(if (entry.restored) "Restored" else "Restore")
                    }
                }
            }
        }
    }
}

@Composable
fun BriefingFeedScreen(
    state: CompanionUiState,
    onRefresh: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Daily Morning Briefing", fontWeight = FontWeight.Bold)
                    Text("Offline Queue: ${state.offlineQueueCount} routine item(s)")
                }
            }
        }
        item {
            Button(modifier = Modifier.fillMaxWidth(), onClick = onRefresh) {
                Text("Refresh Feed")
            }
        }
        items(state.feedItems) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(item.sentence, modifier = Modifier.padding(14.dp))
            }
        }
    }
}
