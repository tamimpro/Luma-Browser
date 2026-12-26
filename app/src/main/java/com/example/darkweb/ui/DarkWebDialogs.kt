package com.example.darkweb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.darkweb.DarkWebNotice
import com.example.darkweb.DarkWebNoticeAction
import com.example.darkweb.DarkWebNoticeSeverity
import com.example.darkweb.DarkWebPolicy
import com.example.darkweb.TorBridgeConfig
import com.example.darkweb.TorConnectionState
import com.example.darkweb.TorSecurityLevel

/**
 * Decryption-animated Warning and Tips popup for all DarkWeb security triggers.
 * Shows severity, plain-language explanation, optional technical detail, and relevant actions.
 */
@Composable
fun DarkWebNoticeDialog(
    notice: DarkWebNotice,
    animate: Boolean,
    onAction: (DarkWebNoticeAction) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = when (notice.severity) {
        DarkWebNoticeSeverity.CRITICAL -> DarkWebPalette.Crimson
        DarkWebNoticeSeverity.WARNING -> DarkWebPalette.Amber
        DarkWebNoticeSeverity.TIP -> DarkWebPalette.ElectricCyan
    }
    val icon = when (notice.severity) {
        DarkWebNoticeSeverity.CRITICAL -> Icons.Rounded.Security
        DarkWebNoticeSeverity.WARNING -> Icons.Rounded.WarningAmber
        DarkWebNoticeSeverity.TIP -> Icons.Rounded.Info
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DarkWebPalette.Surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.5.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                .testTag("darkweb_notice_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = notice.severity.label,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = notice.severity.label,
                            color = accent,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                        DecryptingText(
                            text = notice.title,
                            animate = animate,
                            color = DarkWebPalette.TextPrimary,
                            style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                            durationMs = 420
                        )
                    }
                }

                DecryptingText(
                    text = notice.message,
                    animate = animate,
                    color = DarkWebPalette.TextSecondary,
                    style = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp, fontFamily = FontFamily.SansSerif),
                    durationMs = 480
                )

                if (notice.detail.isNotBlank()) {
                    Text(
                        text = notice.detail,
                        color = DarkWebPalette.ElectricCyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF060B12), RoundedCornerShape(10.dp))
                            .border(1.dp, DarkWebPalette.GlassBorder, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    notice.actions.forEachIndexed { idx, action ->
                        val isPrimary = idx == 0
                        if (isPrimary) {
                            Button(
                                onClick = { onAction(action) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = Color(0xFF060A0F)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("darkweb_notice_action_${action.name.lowercase()}")
                            ) {
                                Text(action.label, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onAction(action) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("darkweb_notice_action_${action.name.lowercase()}")
                            ) {
                                Text(action.label, color = DarkWebPalette.TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DarkWebSecurityLevelDialog(
    current: TorSecurityLevel,
    onSelect: (TorSecurityLevel) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DarkWebPalette.Surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, DarkWebPalette.GlassBorder, RoundedCornerShape(20.dp))
                .testTag("darkweb_security_level_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tor Security Level",
                    color = DarkWebPalette.NeonGreen,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = "Applies strictly inside DarkWeb tabs. Normal and Private tabs are unaffected.",
                    color = DarkWebPalette.TextSecondary,
                    fontSize = 12.5.sp
                )
                TorSecurityLevel.entries.forEach { level ->
                    val selected = level == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .background(
                                if (selected) DarkWebPalette.NeonGreen.copy(alpha = 0.1f) else Color(0xFF070C14),
                                RoundedCornerShape(12.dp)
                            )
                            .border(
                                1.dp,
                                if (selected) DarkWebPalette.NeonGreen else DarkWebPalette.TextDim.copy(alpha = 0.3f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelect(level) }
                            .padding(12.dp)
                            .testTag("darkweb_security_level_${level.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onSelect(level) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = DarkWebPalette.NeonGreen,
                                unselectedColor = DarkWebPalette.TextDim
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = level.title,
                                color = DarkWebPalette.TextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = level.summary,
                                color = DarkWebPalette.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Close", color = DarkWebPalette.ElectricCyan)
                }
            }
        }
    }
}

@Composable
fun DarkWebBridgeConfigDialog(
    initialConfig: TorBridgeConfig,
    onSave: (TorBridgeConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var enabled by remember(initialConfig) { mutableStateOf(initialConfig.enabled) }
    var linesText by remember(initialConfig) { mutableStateOf(initialConfig.customLines) }
    val preview = remember(linesText, enabled) {
        if (enabled && linesText.isNotBlank()) DarkWebPolicy.validateBridgeLines(linesText) else null
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DarkWebPalette.Surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, DarkWebPalette.GlassBorder, RoundedCornerShape(20.dp))
                .testTag("darkweb_bridge_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Tor Bridges",
                    color = DarkWebPalette.ElectricCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = "This embedded Tor library (tor-android 0.4.9.17) supports standard vanilla Tor bridge lines directly. Pluggable transport binaries such as obfs4proxy and Snowflake are not bundled in this build.",
                    color = DarkWebPalette.TextSecondary,
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enable custom bridges", color = DarkWebPalette.TextPrimary, fontSize = 14.sp)
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = DarkWebPalette.NeonGreen),
                        modifier = Modifier.testTag("darkweb_bridge_toggle")
                    )
                }
                OutlinedTextField(
                    value = linesText,
                    onValueChange = { linesText = it },
                    enabled = enabled,
                    label = { Text("Bridge lines (IP:PORT [FINGERPRINT])") },
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DarkWebPalette.NeonGreen,
                        unfocusedBorderColor = DarkWebPalette.TextDim,
                        focusedTextColor = DarkWebPalette.TextPrimary,
                        unfocusedTextColor = DarkWebPalette.TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("darkweb_bridge_input")
                )
                if (preview != null) {
                    Text(
                        text = preview.summaryMessage,
                        color = if (preview.isValid && preview.unsupportedTransports.isEmpty()) {
                            DarkWebPalette.NeonGreen
                        } else {
                            DarkWebPalette.Amber
                        },
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Cancel", color = DarkWebPalette.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(TorBridgeConfig(enabled = enabled, customLines = linesText.trim())) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkWebPalette.NeonGreen,
                            contentColor = Color(0xFF060A0F)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("darkweb_bridge_save")
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun DarkWebTorControlsDialog(
    torState: TorConnectionState,
    securityLevel: TorSecurityLevel,
    onReconnect: () -> Unit,
    onNewCircuit: () -> Unit,
    onNewIdentity: () -> Unit,
    onOpenBridges: () -> Unit,
    onOpenSecurityLevel: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = DarkWebPalette.Surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, DarkWebPalette.GlassBorder, RoundedCornerShape(20.dp))
                .testTag("darkweb_tor_controls_dialog")
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Tor Controls",
                    color = DarkWebPalette.NeonGreen,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    text = "Status: ${torState.phase.label} (${torState.bootstrapPercent}%)",
                    color = DarkWebPalette.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp
                )
                Text(
                    text = buildString {
                        append("SOCKS5: ")
                        append(if (torState.socksPort in 1..65535) "127.0.0.1:${torState.socksPort} (remote DNS)" else "inactive")
                        append("\nCircuit: ")
                        append(if (torState.circuitReady) "Ready (${torState.activeCircuitId ?: "built"})" else "Not built")
                        append("\nSecurity: ${securityLevel.title}")
                        if (torState.usingBridges) append("\nBridges: Enabled (vanilla)")
                    },
                    color = DarkWebPalette.TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF060B12), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                )

                val actionRows = listOf(
                    "New Circuit" to onNewCircuit,
                    "New Identity (Clear DarkWeb Data)" to onNewIdentity,
                    "Reconnect Tor" to onReconnect,
                    "Security Level (${securityLevel.shortLabel})" to onOpenSecurityLevel,
                    "Bridge Configuration" to onOpenBridges
                )
                actionRows.forEach { (label, click) ->
                    OutlinedButton(
                        onClick = { onDismiss(); click() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                    ) {
                        Text(label, color = DarkWebPalette.TextPrimary)
                    }
                }
                Button(
                    onClick = { onDismiss(); onDisconnect() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkWebPalette.Crimson,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("darkweb_disconnect_button")
                ) {
                    Text("Disconnect Tor", fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .minimumInteractiveComponentSize()
                ) {
                    Text("Close", color = DarkWebPalette.ElectricCyan)
                }
            }
        }
    }
}
