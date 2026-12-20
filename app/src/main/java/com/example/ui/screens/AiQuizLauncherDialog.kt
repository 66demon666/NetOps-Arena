package com.example.ui.screens

import com.example.ui.text.AppText

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import com.example.ui.components.DifficultySelector
import com.example.ui.components.InfoNote
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.LauncherSheet
import com.example.ui.components.MetricCell
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.gutter
import com.example.R
import com.example.data.ai.AiCacheMode
import com.example.data.ai.AiCachePrefs
import com.example.model.GameMode
import com.example.model.QuizDifficulty
import com.example.ui.NetOpsUiState
import com.example.ui.components.AiCacheSettingsDialog
import com.example.ui.components.BlueprintModuleTile
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.BlueprintSectionHeader
import com.example.ui.components.TopologyMissionLauncherDialog
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
internal fun AiQuizLauncherDialog(
    uiState: NetOpsUiState,
    onDismiss: () -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onStart: (focus: String, difficulty: QuizDifficulty) -> Unit,
    onOpenApiSettings: () -> Unit
) {
    val presets = remember {
        listOf(
            AppText.get(R.string.ai_quiz_launcher_dialog_adaptivno_po_slabym_temam),
            "BGP & OSPF Troubleshooting",
            "VXLAN EVPN & MTU",
            "TCP / QUIC / HTTP/3",
            "Linux Netfilter & WireGuard"
        )
    }
    var selectedPreset by remember { mutableStateOf(presets.first()) }
    var customFocus by remember { mutableStateOf("") }

    LauncherSheet(
        onDismissRequest = { if (!uiState.isGeneratingAiQuiz) onDismiss() },
        title = { Text(stringResource(R.string.ai_quiz_launcher_dialog_kviz_s_neyrosetyu)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.ai_quiz_launcher_dialog_model_sgeneriruet_4_unikalnyh),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!uiState.aiConfig.isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.ai_quiz_launcher_dialog_api_klyuch_esche_ne),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            OutlinedButton(onClick = onOpenApiSettings, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.ai_quiz_launcher_dialog_pereyti_k_nastroykam_api))
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuizDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = uiState.selectedDifficulty == diff,
                                onClick = { onSelectDifficulty(diff) },
                                label = { Text(diff.badge) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { p ->
                            FilterChip(
                                selected = customFocus.isBlank() && selectedPreset == p,
                                onClick = {
                                    selectedPreset = p
                                    customFocus = ""
                                },
                                label = { Text(p) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customFocus,
                        onValueChange = { customFocus = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.ai_quiz_launcher_dialog_svoya_tema_protokol)) },
                        placeholder = { Text(stringResource(R.string.ai_quiz_launcher_dialog_napr_mpls_l3vpn_ili)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_quiz_focus_input")
                    )
                }

                uiState.aiQuizError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val focus = customFocus.trim().ifBlank { selectedPreset }
                    onStart(focus, uiState.selectedDifficulty)
                },
                enabled = uiState.aiConfig.isConfigured && !uiState.isGeneratingAiQuiz,
                modifier = Modifier.testTag("ai_quiz_confirm_start")
            ) {
                if (uiState.isGeneratingAiQuiz) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ai_quiz_launcher_dialog_generaciya))
                } else {
                    Text(stringResource(R.string.ai_quiz_launcher_dialog_nachat_kviz))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !uiState.isGeneratingAiQuiz
            ) {
                Text(stringResource(R.string.manual_anatomy_embed_section_otmena))
            }
        }
    )
}
