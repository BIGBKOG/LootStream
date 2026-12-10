package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.TranscodeCodec
import com.example.data.model.TranscodeMode
import com.example.data.model.TranscodeQuality
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.ui.LootStreamViewModel
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonGreen
import com.example.ui.theme.NeonPurple

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HardwareTranscodeSettingsSection(
    viewModel: LootStreamViewModel
) {
    val lang = LocalAppLanguage.current
    val transcodeMode by viewModel.transcodeMode.collectAsState()
    val transcodeQuality by viewModel.transcodeQuality.collectAsState()
    val transcodeCodec by viewModel.transcodeCodec.collectAsState()
    val servers by viewModel.servers.collectAsState()
    val capabilitiesMap by viewModel.hostTranscodeCapabilities.collectAsState()

    SectionHeader(
        title = when (lang) {
            AppLanguage.SPANISH -> "TRANSCODIFICACIÓN HARDWARE (INTEL Y AMD)"
            AppLanguage.FRENCH -> "TRANSCODAGE MATÉRIEL (INTEL ET AMD)"
            AppLanguage.ENGLISH -> "HARDWARE TRANSCODING (INTEL & AMD)"
        },
        icon = Icons.Default.Memory
    )
    Spacer(modifier = Modifier.height(8.dp))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = when (lang) {
                AppLanguage.SPANISH -> "Acelera la transmisión desde tu PC con Intel Quick Sync / VA-API o AMD AMF / Radeon VA-API."
                AppLanguage.FRENCH -> "Accélérez le streaming PC avec Intel Quick Sync / VA-API ou AMD AMF / Radeon VA-API."
                AppLanguage.ENGLISH -> "Stream smoothly with Intel Quick Sync / VA-API or AMD AMF / Radeon VA-API hardware encoding on your PC host."
            },
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = when (lang) {
                AppLanguage.SPANISH -> "Motor GPU"
                AppLanguage.FRENCH -> "Moteur GPU"
                AppLanguage.ENGLISH -> "Encoder Engine"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TranscodeMode.entries.forEach { mode ->
                val selected = mode == transcodeMode
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .tvFocusRing(interaction, shape = RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { viewModel.setTranscodeMode(mode) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("transcode_mode_${mode.apiValue}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)

        Text(
            text = when (lang) {
                AppLanguage.SPANISH -> "Calidad y Bitrate Máximo"
                AppLanguage.FRENCH -> "Qualité et Débit Maximal"
                AppLanguage.ENGLISH -> "Target Quality & Bitrate"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TranscodeQuality.entries.forEach { quality ->
                val selected = quality == transcodeQuality
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) NeonCyan.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) NeonCyan else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .tvFocusRing(interaction, shape = RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { viewModel.setTranscodeQuality(quality) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("transcode_quality_${quality.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = quality.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selected) NeonCyan else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)

        Text(
            text = when (lang) {
                AppLanguage.SPANISH -> "Códec de Salida GPU"
                AppLanguage.FRENCH -> "Codec Vidéo GPU"
                AppLanguage.ENGLISH -> "Output Codec"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            TranscodeCodec.entries.forEach { codec ->
                val selected = codec == transcodeCodec
                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) NeonPurple.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) NeonPurple else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .tvFocusRing(interaction, shape = RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) { viewModel.setTranscodeCodec(codec) }
                        .padding(vertical = 10.dp)
                        .testTag("transcode_codec_${codec.apiValue}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = codec.label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = if (selected) NeonPurple else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (servers.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)

            servers.forEach { srv ->
                val caps = capabilitiesMap[srv.id]
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = srv.name,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (caps?.hasAnyHardwareGpu == true) {
                                    NeonGreen.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ) {
                                Text(
                                    text = caps?.summaryBadge ?: "Probing...",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (caps?.hasAnyHardwareGpu == true) NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (caps != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HostGpuVendorBadge(
                                    label = if (caps.intelAvailable) {
                                        "Intel: ${caps.intelEncoders.joinToString("/")}"
                                    } else {
                                        "Intel: Not detected"
                                    },
                                    active = caps.intelAvailable
                                )
                                HostGpuVendorBadge(
                                    label = if (caps.amdAvailable) {
                                        "AMD: ${caps.amdEncoders.joinToString("/")}"
                                    } else {
                                        "AMD: Not detected"
                                    },
                                    active = caps.amdAvailable
                                )
                            }
                            if (caps.gpuDevices.isNotEmpty()) {
                                Text(
                                    text = caps.gpuDevices.joinToString(" • ") { it.name },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = "Host GPU capabilities not loaded yet.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { viewModel.refreshHostTranscodeCapabilities() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("reprobe_host_gpus_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = when (lang) {
                        AppLanguage.SPANISH -> "Re-detectar GPU Intel y AMD"
                        AppLanguage.FRENCH -> "Re-détecter GPU Intel et AMD"
                        AppLanguage.ENGLISH -> "Re-Probe Host Intel & AMD GPUs"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HostGpuVendorBadge(
    label: String,
    active: Boolean
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (active) NeonCyan.copy(alpha = 0.14f) else Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (active) NeonCyan.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) NeonCyan else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
