package com.example.darkweb.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.darkweb.DarkWebBrowserState
import com.example.darkweb.DarkWebPolicy
import com.example.darkweb.DarkWebSearchEngine
import com.example.darkweb.TorConnectionState
import com.example.darkweb.TorPhase
import com.example.darkweb.TorSecurityLevel

@Composable
fun DarkWebEntranceScreen(
    animate: Boolean,
    torState: TorConnectionState,
    onHideMe: () -> Unit,
    onExitToNormalBrowser: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        DarkWebTerminalBackdrop(animate = animate, accentColor = DarkWebPalette.NeonGreen)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = DarkWebPalette.NeonGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(
                        1.dp,
                        DarkWebPalette.NeonGreen.copy(alpha = 0.55f),
                        RoundedCornerShape(10.dp)
                    )
                ) {
                    Text(
                        text = "LUMA // DARKWEB",
                        color = DarkWebPalette.NeonGreen,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                IconButton(
                    onClick = onExitToNormalBrowser,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("darkweb_entrance_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Return to normal browser",
                        tint = DarkWebPalette.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            TorCircuitOrb(
                progressPercent = if (torState.isReadyForTraffic) 100 else 18,
                isConnected = torState.isReadyForTraffic,
                isError = torState.phase == TorPhase.ERROR,
                animate = animate
            )

            Spacer(modifier = Modifier.height(26.dp))

            DecryptingText(
                text = "DARKWEB TAB",
                animate = animate,
                color = DarkWebPalette.NeonGreen,
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            DecryptingText(
                text = "Isolated embedded Tor routing. Zero direct fallback. Separate profile, cookies, DNS, and storage.",
                animate = animate,
                color = DarkWebPalette.TextSecondary,
                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontFamily = FontFamily.SansSerif),
                textAlign = TextAlign.Center,
                durationMs = 600,
                modifier = Modifier.widthIn(max = 360.dp)
            )

            Spacer(modifier = Modifier.height(20.dp))

            GlassTerminalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (torState.isReadyForTraffic) {
                            "> Tor circuit ready on loopback SOCKS5"
                        } else {
                            "> Embedded Tor: tor-android 0.4.9.17 (inactive)"
                        },
                        color = DarkWebPalette.ElectricCyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "> DNS: Remote over Tor SOCKS5 | DoH: Off | WebRTC: Off",
                        color = DarkWebPalette.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1.2f))

            Button(
                onClick = onHideMe,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkWebPalette.NeonGreen,
                    contentColor = Color(0xFF04100B)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .height(56.dp)
                    .testTag("darkweb_hide_me_button")
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Hide Me",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
fun DarkWebConnectingScreen(
    animate: Boolean,
    torState: TorConnectionState,
    onRetry: () -> Unit,
    onCancelDisconnect: () -> Unit
) {
    val isError = torState.phase == TorPhase.ERROR
    val accent = if (isError) DarkWebPalette.Crimson else DarkWebPalette.ElectricCyan

    Box(modifier = Modifier.fillMaxSize()) {
        DarkWebTerminalBackdrop(animate = animate, accentColor = accent)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.weight(0.8f))

            TorCircuitOrb(
                progressPercent = torState.bootstrapPercent,
                isConnected = torState.isReadyForTraffic,
                isError = isError,
                animate = animate
            )

            Spacer(modifier = Modifier.height(22.dp))

            DecryptingText(
                text = if (isError) "CONNECTION FAILED" else "Hiding You",
                animate = animate,
                color = if (isError) DarkWebPalette.Crimson else DarkWebPalette.ElectricCyan,
                style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "${torState.bootstrapPercent}%",
                color = DarkWebPalette.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp,
                modifier = Modifier.testTag("darkweb_bootstrap_percent")
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { (torState.bootstrapPercent.coerceIn(0, 100)) / 100f },
                color = accent,
                trackColor = DarkWebPalette.TextDim.copy(alpha = 0.25f),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )

            Spacer(modifier = Modifier.height(14.dp))

            GlassTerminalCard(
                borderColor = accent.copy(alpha = 0.4f),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "STAGE: ${torState.phase.label}",
                        color = accent,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = if (isError) {
                            torState.errorMessage ?: "Tor could not bootstrap on this network."
                        } else {
                            torState.bootstrapSummary
                        },
                        color = DarkWebPalette.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    if (!torState.bridgeNotice.isNullOrBlank()) {
                        Text(
                            text = torState.bridgeNotice,
                            color = DarkWebPalette.Amber,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = "Fail-closed: no web page can load directly while Tor connects.",
                        color = DarkWebPalette.TextDim,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1.1f))

            if (isError) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkWebPalette.NeonGreen,
                        contentColor = Color(0xFF04100B)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .height(52.dp)
                        .testTag("darkweb_retry_connect_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Retry Tor Connection", fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            OutlinedButton(
                onClick = onCancelDisconnect,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .height(52.dp)
                    .testTag("darkweb_cancel_connect_button")
            ) {
                Text(
                    text = "Cancel / Disconnect",
                    color = DarkWebPalette.TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun DarkWebConfirmEntryScreen(
    animate: Boolean,
    torState: TorConnectionState,
    onEnter: () -> Unit,
    onGoBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        DarkWebTerminalBackdrop(animate = animate, accentColor = DarkWebPalette.Violet)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            GlassTerminalCard(
                borderColor = DarkWebPalette.NeonGreen.copy(alpha = 0.6f),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = "DarkWeb caution",
                        tint = DarkWebPalette.Amber,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "TOR CIRCUIT READY // VERIFICATION",
                        color = DarkWebPalette.NeonGreen,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    DecryptingText(
                        text = DarkWebPolicy.CONFIRM_ENTRY_QUESTION,
                        animate = animate,
                        color = DarkWebPalette.TextPrimary,
                        style = TextStyle(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp
                        ),
                        textAlign = TextAlign.Center,
                        durationMs = 680
                    )
                    Text(
                        text = "Tor connected (${torState.bootstrapPercent}% · SOCKS5 127.0.0.1:${torState.socksPort}). Only proceed if you understand .onion risks, phishing links, and download safety.",
                        color = DarkWebPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onEnter,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DarkWebPalette.NeonGreen,
                            contentColor = Color(0xFF04100B)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("darkweb_confirm_enter_button")
                    ) {
                        Text("Enter", fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                    }
                    OutlinedButton(
                        onClick = onGoBack,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("darkweb_confirm_back_button")
                    ) {
                        Text("Go Back", color = DarkWebPalette.TextPrimary, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
    }
}

@Composable
fun DarkWebHomeScreen(
    animate: Boolean,
    torState: TorConnectionState,
    browserState: DarkWebBrowserState,
    onSubmitQueryOrUrl: (String) -> Unit,
    onSelectEngine: (DarkWebSearchEngine) -> Unit,
    onOpenTorControls: () -> Unit,
    onOpenSecurityLevel: () -> Unit,
    onOpenBridges: () -> Unit,
    onNewCircuit: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchText by remember { mutableStateOf("") }

    Box(modifier = modifier.fillMaxSize()) {
        DarkWebTerminalBackdrop(
            animate = animate,
            accentColor = if (torState.isReadyForTraffic) DarkWebPalette.NeonGreen else DarkWebPalette.Amber
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header & Tor status chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    DecryptingText(
                        text = "LUMA DARKWEB",
                        animate = animate,
                        color = DarkWebPalette.NeonGreen,
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
                        durationMs = 450
                    )
                    Text(
                        text = if (torState.isReadyForTraffic) {
                            "Tor Connected · 127.0.0.1:${torState.socksPort}"
                        } else {
                            "Tor ${torState.phase.label} · Fail-closed"
                        },
                        color = if (torState.isReadyForTraffic) DarkWebPalette.ElectricCyan else DarkWebPalette.Amber,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = if (torState.isReadyForTraffic) {
                        DarkWebPalette.NeonGreen.copy(alpha = 0.14f)
                    } else {
                        DarkWebPalette.Crimson.copy(alpha = 0.16f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .border(
                            1.dp,
                            if (torState.isReadyForTraffic) DarkWebPalette.NeonGreen else DarkWebPalette.Crimson,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(onClick = onOpenTorControls)
                        .testTag("darkweb_status_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (torState.isReadyForTraffic) DarkWebPalette.NeonGreen else DarkWebPalette.Crimson
                                )
                        )
                        Text(
                            text = if (torState.isReadyForTraffic) "ONION" else "OFF",
                            color = DarkWebPalette.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Search / Address box
            GlassTerminalCard(
                borderColor = DarkWebPalette.ElectricCyan.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = DarkWebPalette.ElectricCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    BasicTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = DarkWebPalette.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(DarkWebPalette.NeonGreen),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (searchText.isNotBlank()) onSubmitQueryOrUrl(searchText)
                            }
                        ),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (searchText.isEmpty()) {
                                    Text(
                                        text = browserState.selectedEngine?.let {
                                            "Search ${it.displayName} or enter .onion"
                                        } ?: "Enter .onion URL or search query",
                                        color = DarkWebPalette.TextDim,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("darkweb_home_search_input")
                    )
                    if (searchText.isNotEmpty()) {
                        IconButton(
                            onClick = { onSubmitQueryOrUrl(searchText) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = "Go over Tor",
                                tint = DarkWebPalette.NeonGreen
                            )
                        }
                    }
                }
            }

            // Quick Circuit & Security strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickTerminalChip(
                    label = "New Circuit",
                    accent = DarkWebPalette.NeonGreen,
                    onClick = onNewCircuit,
                    tag = "darkweb_chip_new_circuit"
                )
                QuickTerminalChip(
                    label = "Security: ${browserState.securityLevel.shortLabel}",
                    accent = DarkWebPalette.ElectricCyan,
                    onClick = onOpenSecurityLevel,
                    tag = "darkweb_chip_security"
                )
                QuickTerminalChip(
                    label = "Bridges",
                    accent = DarkWebPalette.Violet,
                    onClick = onOpenBridges,
                    tag = "darkweb_chip_bridges"
                )
                QuickTerminalChip(
                    label = "Tor Controls",
                    accent = DarkWebPalette.Amber,
                    onClick = onOpenTorControls,
                    tag = "darkweb_chip_controls"
                )
            }

            // Verified DarkWeb Search Engines
            Text(
                text = "VERIFIED DARKWEB SEARCH ENGINES",
                color = DarkWebPalette.TextSecondary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )

            DarkWebSearchEngine.entries.forEach { engine ->
                val selected = browserState.selectedEngine == engine
                GlassTerminalCard(
                    borderColor = if (selected) DarkWebPalette.NeonGreen else DarkWebPalette.GlassBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectEngine(engine) }
                        .testTag("darkweb_engine_${engine.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = engine.displayName,
                                color = DarkWebPalette.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = if (selected) "SELECTED" else engine.statusLabel,
                                color = if (selected) DarkWebPalette.NeonGreen else DarkWebPalette.ElectricCyan,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            )
                        }
                        Text(
                            text = engine.onionHost,
                            color = DarkWebPalette.TextDim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = engine.sourceVerificationNote,
                            color = DarkWebPalette.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Text(
                text = "Note: Unverified or unstable directories (Deepr, OnionFind, Haystak, Torch) are omitted to protect you from phishing clones.",
                color = DarkWebPalette.TextDim,
                fontSize = 11.sp
            )

            // Luma DW Help card (duck.ai through Tor)
            GlassTerminalCard(
                borderColor = DarkWebPalette.Violet.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenHelp)
                    .testTag("darkweb_help_card")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(DarkWebPalette.Violet.copy(alpha = 0.3f), DarkWebPalette.ElectricCyan.copy(alpha = 0.25f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HelpOutline,
                            contentDescription = DarkWebPolicy.LUMA_DW_HELP_TITLE,
                            tint = DarkWebPalette.ElectricCyan
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = DarkWebPolicy.LUMA_DW_HELP_TITLE,
                            color = DarkWebPalette.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "${DarkWebPolicy.LUMA_DW_HELP_PROVIDER_LABEL} (duck.ai over Tor). Nothing is auto-sent.",
                            color = DarkWebPalette.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickTerminalChip(
    label: String,
    accent: Color,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        color = accent.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Text(
            text = label,
            color = accent,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            maxLines = 1
        )
    }
}

@Composable
fun DarkWebHelpFallbackView(
    errorMessage: String,
    onRetry: () -> Unit,
    onOpenDdgOnionSearch: () -> Unit,
    onBackHome: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkWebPalette.Void)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassTerminalCard(
            borderColor = DarkWebPalette.Violet.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = DarkWebPolicy.LUMA_DW_HELP_TITLE,
                    color = DarkWebPalette.ElectricCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                Text(
                    text = DarkWebPolicy.LUMA_DW_HELP_PROVIDER_LABEL,
                    color = DarkWebPalette.Violet,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp
                )
                Text(
                    text = errorMessage,
                    color = DarkWebPalette.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = DarkWebPalette.NeonGreen,
                        contentColor = Color(0xFF04100B)
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Retry duck.ai over Tor", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenDdgOnionSearch,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Open DuckDuckGo Onion Search", color = DarkWebPalette.TextPrimary)
                }
                OutlinedButton(
                    onClick = onBackHome,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Back to DarkWeb Home", color = DarkWebPalette.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun DarkWebBottomToolbar(
    torState: TorConnectionState,
    browserState: DarkWebBrowserState,
    tabCount: Int,
    onSubmitUrl: (String) -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenControls: () -> Unit,
    onOpenSecurityLevel: () -> Unit,
    onOpenTabSwitcher: () -> Unit
) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember(browserState.currentUrl) { mutableStateOf(browserState.currentUrl) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF070C14))
            .border(width = 1.dp, color = DarkWebPalette.GlassBorder)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
    ) {
        if (browserState.isLoading) {
            LinearProgressIndicator(
                progress = { (browserState.loadProgress.coerceIn(5, 100)) / 100f },
                color = DarkWebPalette.NeonGreen,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = if (browserState.canGoBack) onBack else onHome,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = if (browserState.canGoBack) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.Home,
                    contentDescription = if (browserState.canGoBack) "Back" else "DarkWeb Home",
                    tint = DarkWebPalette.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF101927))
                    .border(
                        1.dp,
                        when {
                            !torState.isReadyForTraffic -> DarkWebPalette.Crimson.copy(alpha = 0.7f)
                            browserState.isCurrentOnion -> DarkWebPalette.NeonGreen.copy(alpha = 0.65f)
                            else -> DarkWebPalette.ElectricCyan.copy(alpha = 0.45f)
                        },
                        RoundedCornerShape(14.dp)
                    )
                    .clickable(enabled = !editing) {
                        draft = browserState.currentUrl
                        editing = true
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when {
                        !torState.isReadyForTraffic -> Icons.Rounded.WarningAmber
                        browserState.isCurrentOnion -> Icons.Rounded.Security
                        browserState.isSecureHttps -> Icons.Rounded.Lock
                        else -> Icons.Rounded.Public
                    },
                    contentDescription = "Tor security status",
                    tint = when {
                        !torState.isReadyForTraffic -> DarkWebPalette.Crimson
                        browserState.isCurrentOnion -> DarkWebPalette.NeonGreen
                        else -> DarkWebPalette.ElectricCyan
                    },
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                if (editing) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = DarkWebPalette.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.5.sp
                        ),
                        cursorBrush = SolidColor(DarkWebPalette.NeonGreen),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                editing = false
                                onSubmitUrl(draft)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("darkweb_address_input")
                    )
                    IconButton(
                        onClick = { editing = false },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Cancel editing",
                            tint = DarkWebPalette.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    val label = when {
                        browserState.currentUrl.isNotBlank() ->
                            DarkWebPolicy.extractHost(browserState.currentUrl).ifBlank { browserState.currentUrl }
                        else -> browserState.selectedEngine?.displayName ?: "DarkWeb Home"
                    }
                    Text(
                        text = label,
                        color = DarkWebPalette.TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (browserState.isCurrentOnion) {
                        Text(
                            text = "ONION",
                            color = DarkWebPalette.NeonGreen,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        )
                    }
                }
            }

            IconButton(
                onClick = onOpenSecurityLevel,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "Security level ${browserState.securityLevel.shortLabel}",
                    tint = DarkWebPalette.ElectricCyan,
                    modifier = Modifier.size(20.dp)
                )
            }

            IconButton(
                onClick = onOpenTabSwitcher,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("darkweb_tab_switcher_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Tab,
                        contentDescription = "Switch tabs ($tabCount)",
                        tint = DarkWebPalette.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            IconButton(
                onClick = onOpenControls,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("darkweb_controls_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Tor controls",
                    tint = DarkWebPalette.NeonGreen,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
