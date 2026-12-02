package com.shenanigans.sacc.companion.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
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
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        if (state.standbyRevoked) {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Kill Switch Active — Read-Only Standby Mode", modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Bold)
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val dotColor = when (state.trafficColor) {
                    "red" -> Color.Red
                    "yellow" -> Color.Yellow
                    else -> Color.Green
                }
                Surface(shape = MaterialTheme.shapes.small, color = dotColor, modifier = Modifier.size(12.dp)) {}
                Spacer(modifier = Modifier.width(8.dp))
                Text(state.healthSummary)
            }
        }

        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("RTX 5070 Vitality", fontWeight = FontWeight.Bold)
                Text("VRAM: ${state.vramUsedGb} / ${state.vramTotalGb} GB")
                Text("Temp: ${state.gpuTempC}°C")
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(
                checked = state.autoPilotEnabled,
                onCheckedChange = onToggleAutoPilot
            )
            Button(onClick = onRefresh) { Text("Refresh") }
            Button(onClick = onOpenPairing) { Text("Pair PC (QR)") }
            Button(onClick = onPanicKillSwitch, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) {
                Text("Panic Kill Switch")
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("30m", "2h", "Tomorrow").forEach { time ->
                OutlinedButton(onClick = { onSnooze(time) }) { Text(time) }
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
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(state.pendingApprovals) { approval ->
            Card(modifier = Modifier.padding(8.dp).fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(approval.operation)
                    Text("Worker: ${approval.workerId}", style = MaterialTheme.typography.bodySmall)
                    Text(approval.riskDescription)
                    Row(horizontalArrangement = Arrangement.End) {
                        Button(
                            enabled = !state.standbyRevoked,
                            onClick = { onBiometricApprove(approval) }
                        ) { Text("Approve (Biometric)") }
                        IconButton(
                            enabled = !state.standbyRevoked,
                            onClick = { onDeny(approval) }
                        ) { Text("Deny") }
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
    var query by mutableStateOf("")

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onSearchChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Ctrl+K Search Workers") }
        )
        Button(onClick = { onRunCommand(query) }, modifier = Modifier.padding(top = 8.dp)) {
            Text("Run")
        }
        Text("${state.workers.size} Local Agents", modifier = Modifier.padding(top = 16.dp), fontWeight = FontWeight.Bold)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.workers) { worker ->
                Card(modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth()) {
                    Text("Worker: ${worker.id}")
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
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Badge(modifier = Modifier.align(Alignment.End)) {
            Text("Tuesdays & Fridays 3:00 AM")
        }
        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("hf_model_scout", fontWeight = FontWeight.Bold)
                Text("Never auto-downloads without your biometric A2 approval")
                Button(onClick = { onApproveModel("hf_model_scout") }) {
                    Text("Approve Download (Biometric)")
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("prompt_optimizer", fontWeight = FontWeight.Bold)
                Button(onClick = onUndoPromptChange) {
                    Text("Undo Last Prompt Tune")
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
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("14-Day Reversible Undo Vault", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.undoEntries) { entry ->
                Card(modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(16.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(entry.summary, fontWeight = FontWeight.SemiBold)
                            Text("${entry.category} • ${entry.entryId}", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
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
}

@Composable
fun BriefingFeedScreen(
    state: CompanionUiState,
    onRefresh: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Daily Morning Briefing", fontWeight = FontWeight.Bold)
                Text("Offline Queue: ${state.offlineQueueCount}")
            }
        }
        Button(onClick = onRefresh) {
            Text("Refresh Feed")
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.feedItems) { item ->
                Card(modifier = Modifier.padding(vertical = 4.dp).fillMaxWidth()) {
                    Text(item.sentence, modifier = Modifier.padding(14.dp))
                }
            }
        }
    }
}
