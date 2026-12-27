package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.AppLocale
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppLanguage

/** Each language is named in itself, so that a person who cannot read the current one finds theirs. */
@Composable
fun LanguageCard() {
    val context = LocalContext.current
    val chosen = remember { AppLocale.chosen(context) }
    var asked by remember { mutableStateOf<Choice?>(null) }
    val choices = listOf(Choice(null, stringResource(R.string.language_system)), Choice(AppLanguage.RU, "Русский"), Choice(AppLanguage.EN, "English"))
    BlueprintCollapsibleCard(
        title = stringResource(R.string.language_title),
        subtitle = stringResource(R.string.language_caption),
        badgeText = AppLanguage.current.tag.uppercase(),
        icon = Icons.Rounded.Language,
        initiallyExpanded = false,
        testTag = "profile_language_collapsible"
    ) {
        choices.forEach { choice ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(choice.language == chosen, role = Role.RadioButton) { if (choice.language != chosen) asked = choice }
                    .testTag("language_${choice.language?.tag ?: "system"}")
            ) {
                RadioButton(selected = choice.language == chosen, onClick = null)
                Text(choice.name, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    asked?.let { choice ->
        AlertDialog(
            onDismissRequest = { asked = null },
            title = { Text(stringResource(R.string.language_change)) },
            text = { Text(stringResource(R.string.language_change_text)) },
            confirmButton = {
                Button(onClick = { AppLocale.choose(context, choice.language) }, modifier = Modifier.testTag("language_confirm")) { Text(stringResource(R.string.language_restart)) }
            },
            dismissButton = { TextButton(onClick = { asked = null }) { Text(stringResource(R.string.language_cancel)) } }
        )
    }
}

private data class Choice(val language: AppLanguage?, val name: String)
