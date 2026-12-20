package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.IdeUiState

@Composable
fun McpTabScreen(
    state: IdeUiState,
    onCopyBearerToken: () -> Unit,
    onRotateBearerToken: () -> Unit,
    onRestartPort: (Int) -> Unit,
    onRefreshMetrics: () -> Unit,
    onAddSchedule: (String, String, Int) -> Unit,
    onToggleSchedule: (String) -> Unit,
    onTriggerScheduleNow: (String) -> Unit,
    onDeleteSchedule: (String) -> Unit
) {
    val health = state.bridgeHealth
    var tokenVisible by remember { mutableStateOf(false) }
    var portInput by remember(health?.port) { mutableStateOf((health?.port ?: state.settings.bridgePort).toString()) }
    var schedLabel by remember { mutableStateOf("") }
    var schedInstruction by remember { mutableStateOf("") }
    var schedMinutes by remember { mutableStateOf("60") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Localhost MCP/HTTP Bridge Status
        item(key = "mcp_server_status") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Local MCP / HTTP Bridge Server",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = EmeraldContainer
                        ) {
                            Text(
                                text = if (health?.status == "ok") "127.0.0.1 ONLINE" else "STARTING",
                                fontFamily = MonoFontFamily,
                                fontSize = 10.sp,
                                color = EmeraldSuccess,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(onClick = onRefreshMetrics) {
                            Icon(Icons.Default.Refresh, "Refresh bridge status", tint = CyanPrimary)
                        }
                    }

                    val endpoint = "http://127.0.0.1:${health?.port ?: state.settings.bridgePort}/mcp"
                    Text(
                        text = "Endpoint: $endpoint\nWebSocket: ws://127.0.0.1:${health?.port ?: state.settings.bridgePort}/ws/events\nVersion: ${health?.version ?: "0.1.0"} (code ${health?.versionCode ?: 1}) • CLI Supervisor: DISABLED",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it.filter(Char::isDigit).take(5) },
                            label = { Text("Localhost Port") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mcp_port_input")
                        )
                        OutlinedButton(
                            onClick = { portInput.toIntOrNull()?.let(onRestartPort) },
                            modifier = Modifier.testTag("mcp_restart_port_button"),
                            border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.6f))
                        ) {
                            Text("Apply Port", color = CyanPrimary)
                        }
                    }
                }
            }
        }

        // Runtime Device-Generated Bearer Token
        item(key = "mcp_bearer_token") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, null, tint = CyanPrimary, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Device Bearer Token", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    }
                    Text(
                        text = "Required in `Authorization: Bearer <token>` for external agents (Muse, Claude Code, custom bots). Strictly bound to 127.0.0.1.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ObsidianCanvas,
                        border = BorderStroke(1.dp, BorderHairline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (tokenVisible) state.bridgeBearerToken else "•".repeat(28),
                                fontFamily = MonoFontFamily,
                                fontSize = 11.sp,
                                color = EmeraldSuccess,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { tokenVisible = !tokenVisible }) {
                                Icon(
                                    imageVector = if (tokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle token visibility",
                                    tint = TextSecondary
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onCopyBearerToken,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_bearer_token_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Token")
                        }
                        OutlinedButton(
                            onClick = onRotateBearerToken,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rotate_bearer_token_button"),
                            border = BorderStroke(1.dp, AmberWarning)
                        ) {
                            Icon(Icons.Default.Refresh, null, tint = AmberWarning, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rotate", color = AmberWarning)
                        }
                    }
                }
            }
        }

        // Connected External Agents List
        item(key = "mcp_connected_agents") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Active Connected Agents (${state.connectedAgents.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    if (state.connectedAgents.isEmpty()) {
                        Text(
                            text = "No external MCP agents connected yet. Point Muse, Claude Code, or a custom client to POST http://127.0.0.1:${health?.port ?: 8765}/mcp with your bearer token.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    } else {
                        state.connectedAgents.forEach { agent ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = ElevatedCard,
                                border = BorderStroke(1.dp, BorderHairline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(agent.name, style = MaterialTheme.typography.titleSmall, color = CyanPrimary)
                                        Text(
                                            "v${agent.clientVersion} • ${agent.requestsHandled} RPC calls",
                                            fontFamily = MonoFontFamily,
                                            fontSize = 10.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    Text("ACTIVE", fontFamily = MonoFontFamily, fontSize = 10.sp, color = EmeraldSuccess)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Start-Gate Schedule Manager
        item(key = "start_gate_schedules") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PanelSurface,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Schedule, null, tint = AmberWarning, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Start-Gate Schedule Manager", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    }
                    Text(
                        text = "Start-Gate blocks autonomous runs unless explicitly triggered in Chat or via an enabled schedule below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = schedLabel,
                        onValueChange = { schedLabel = it },
                        label = { Text("Schedule label (e.g., Nightly Build Check)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = schedInstruction,
                        onValueChange = { schedInstruction = it },
                        label = { Text("Instruction to arm when triggered") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = schedMinutes,
                            onValueChange = { schedMinutes = it.filter(Char::isDigit).take(4) },
                            label = { Text("Interval (min)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                onAddSchedule(schedLabel, schedInstruction, schedMinutes.toIntOrNull() ?: 60)
                                schedLabel = ""
                                schedInstruction = ""
                            },
                            enabled = schedLabel.isNotBlank() && schedInstruction.isNotBlank(),
                            modifier = Modifier.testTag("add_schedule_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    if (state.schedules.isNotEmpty()) {
                        HorizontalDivider(color = BorderHairline)
                    }
                    state.schedules.forEach { sched ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ElevatedCard,
                            border = BorderStroke(1.dp, BorderHairline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sched.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    Text(sched.instruction, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                    Text(sched.cronLabel, fontFamily = MonoFontFamily, fontSize = 10.sp, color = CyanPrimary)
                                }
                                Switch(
                                    checked = sched.enabled,
                                    onCheckedChange = { onToggleSchedule(sched.id) }
                                )
                                IconButton(onClick = { onTriggerScheduleNow(sched.id) }) {
                                    Icon(Icons.Default.PlayArrow, "Trigger schedule now", tint = EmeraldSuccess)
                                }
                                IconButton(onClick = { onDeleteSchedule(sched.id) }) {
                                    Icon(Icons.Default.Delete, "Delete schedule", tint = RoseError)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
