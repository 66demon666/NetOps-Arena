package com.warfarellen.netops.arena.ui.components

import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.BuildConfig
import com.warfarellen.netops.arena.R

const val SOURCE_URL = "https://github.com/66demon666/NetOps-Arena"

private enum class AboutPage { PRIVACY, LICENSES }

/** Settings card with the version, the privacy policy and the licences of the app and its parts: app stores require both texts. */
@Composable
fun AboutCard() {
    val uriHandler = LocalUriHandler.current
    var page by remember { mutableStateOf<AboutPage?>(null) }
    var linkFailed by remember { mutableStateOf(false) }

    BlueprintCollapsibleCard(
        title = stringResource(R.string.about_title),
        subtitle = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
        icon = Icons.Rounded.Info,
        testTag = "profile_about_app_collapsible"
    ) {
        OutlinedButton(onClick = { page = AboutPage.PRIVACY }, modifier = Modifier.fillMaxWidth().testTag("about_privacy")) {
            Text(stringResource(R.string.about_privacy))
        }
        OutlinedButton(onClick = { page = AboutPage.LICENSES }, modifier = Modifier.fillMaxWidth().testTag("about_licenses")) {
            Text(stringResource(R.string.about_licenses))
        }
        OutlinedButton(
            onClick = { linkFailed = runCatching { uriHandler.openUri(SOURCE_URL) }.isFailure },
            modifier = Modifier.fillMaxWidth().testTag("about_source")
        ) { Text(stringResource(R.string.about_source)) }
        if (linkFailed) Text(stringResource(R.string.about_no_browser, SOURCE_URL), style = MaterialTheme.typography.bodySmall)
    }

    page?.let { shown ->
        AlertDialog(
            onDismissRequest = { page = null },
            title = { Text(stringResource(if (shown == AboutPage.PRIVACY) R.string.about_privacy else R.string.about_licenses)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).testTag("about_text"),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (shown) {
                        // The dialog already has the title, so the document's own first line is dropped.
                        AboutPage.PRIVACY -> MarkdownLiteText(rawText(R.raw.privacy).substringAfter('\n').trim())
                        AboutPage.LICENSES -> {
                            Text(stringResource(R.string.about_licenses_intro), style = MaterialTheme.typography.bodyMedium)
                            LicenseText(R.raw.license_apache)
                            LicenseText(R.raw.license_ofl)
                            LicenseText(R.raw.license_gpl)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { page = null }) { Text(stringResource(R.string.about_close)) } }
        )
    }
}

@Composable
private fun LicenseText(@RawRes id: Int) {
    Text(rawText(id), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
}

@Composable
private fun rawText(@RawRes id: Int): String {
    val resources = LocalContext.current.resources
    return remember(id) { resources.openRawResource(id).bufferedReader().use { it.readText() } }
}
