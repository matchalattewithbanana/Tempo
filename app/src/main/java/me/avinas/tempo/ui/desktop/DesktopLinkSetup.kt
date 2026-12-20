package me.avinas.tempo.ui.desktop

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.AccentColors
import me.avinas.tempo.ui.appearance.LocalAppearanceRuntimePolicy
import me.avinas.tempo.ui.components.GlassCard
import me.avinas.tempo.ui.components.GlassCardVariant
import me.avinas.tempo.ui.components.TempoLinearLoadingIndicator
import me.avinas.tempo.ui.theme.TempoDarkBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopScanningScreen(
    scannerKey: Int,
    errorMessage: String? = null,
    onQrDetected: (String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCancel)
    var cameraFailed by remember(scannerKey) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TempoDarkBackground)
    ) {
        if (!cameraFailed) {
            key(scannerKey) {
                QrScannerView(
                    modifier = Modifier.fillMaxSize(),
                    onCameraError = { cameraFailed = true },
                    onQrDetected = onQrDetected
                )
            }
        }

        val scannerSurface = AccentColors.Night
        val scannerForeground = Color.White
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val panelMaxHeight = maxHeight
            Column(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (!cameraFailed) {
                        BoxWithConstraints(
                            Modifier.fillMaxSize().padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(minOf(maxWidth, maxHeight, 240.dp))
                                    .border(2.dp, scannerForeground, RoundedCornerShape(16.dp))
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    color = scannerSurface,
                    contentColor = scannerForeground,
                    shape = MaterialTheme.shapes.largeIncreased
                ) {
                    Column(
                        modifier = Modifier.heightIn(max = panelMaxHeight)
                            .verticalScroll(rememberScrollState()).padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (cameraFailed) {
                                    R.string.desktop_scan_camera_unavailable
                                } else {
                                    R.string.desktop_scan_instruction
                                }
                            ),
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                            color = scannerForeground,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        errorMessage?.let { error ->
                            Text(
                                text = error,
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        if (cameraFailed) {
                            Button(
                                onClick = { cameraFailed = false },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scannerForeground,
                                    contentColor = scannerSurface
                                )
                            ) {
                                Text(stringResource(R.string.common_retry))
                            }
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = scannerForeground
                            ),
                            border = BorderStroke(1.dp, scannerForeground)
                        ) {
                            Text(stringResource(R.string.desktop_cancel_scan))
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// UNPAIRED state
// ─────────────────────────────────────────────────────────────────────────────

@Composable
internal fun UnpairedContent(
    uiState: DesktopLinkUiState,
    onScanClick: () -> Unit,
    onManualConnect: (ip: String, port: String, token: String) -> Unit
) {
    val connecting = uiState.phase == PairingPhase.PROCESSING
    val reduceMotion = LocalAppearanceRuntimePolicy.current.reduceMotion
    uiState.errorMessage?.let { error ->
        Text(
            text = error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    if (connecting) {
        TempoLinearLoadingIndicator(modifier = Modifier.fillMaxWidth())
        Text(
            stringResource(R.string.tempo_connecting_to_desktop),
            modifier = Modifier.padding(vertical = 8.dp)
        )
    }
    // Scan button card
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp),
        variant = GlassCardVariant.LowProminence
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (reduceMotion) Modifier else Modifier.animateContentSize())
        ) {
            Icon(
                Icons.Filled.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.desktop_scan_qr_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.desktop_scan_qr_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onScanClick,
                enabled = !connecting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Filled.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.desktop_scan_button))
            }
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Manual entry (collapsible)
    ManualEntrySection(connecting = connecting, onConnect = onManualConnect)
}

@Composable
private fun ManualEntrySection(
    connecting: Boolean,
    onConnect: (ip: String, port: String, token: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val reduceMotion = LocalAppearanceRuntimePolicy.current.reduceMotion
    val expansionLabel = stringResource(
        if (expanded) {
            R.string.appearance_section_expanded
        } else {
            R.string.appearance_section_collapsed
        }
    )
    var ip by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("8766") }
    var direct by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        variant = GlassCardVariant.LowProminence
    ) {
        Column(modifier = if (reduceMotion) Modifier else Modifier.animateContentSize()) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .semantics { stateDescription = expansionLabel }
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.desktop_manual_entry),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (expanded) {
                        Icons.Filled.ExpandLess
                    } else {
                        Icons.Filled.ExpandMore
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = direct,
                        onCheckedChange = { direct = it },
                        enabled = !connecting
                    )
                    Text(stringResource(R.string.tempo_direct_connection_no_desktop_callback))
                }
                if (direct) {
                    Text(
                        stringResource(R.string.tempo_direct_pairing_hint),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    DesktopTextField(
                        value = ip,
                        onValueChange = { ip = it },
                        label = stringResource(R.string.desktop_ip_hint),
                        keyboardType = KeyboardType.Uri
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    DesktopTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = stringResource(R.string.desktop_port_hint),
                        keyboardType = KeyboardType.Number
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                DesktopTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = stringResource(R.string.desktop_token_hint),
                    monospace = true
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        onConnect(if (direct) "" else ip, if (direct) "" else port, token)
                    },
                    enabled = !connecting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.desktop_connect))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// PAIRED state
// ─────────────────────────────────────────────────────────────────────────────
