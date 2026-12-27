package com.warfarellen.netops.arena.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ArchivedItem
import java.text.SimpleDateFormat
import java.util.Date

/** Saved incidents or talks: a tap opens one or goes on with it, without a new request. */
@Composable
fun ArchiveList(items: List<ArchivedItem>, onOpen: (String) -> Unit, onDelete: (String) -> Unit, modifier: Modifier = Modifier) = ListGroup(modifier.testTag("archive")) {
    items.forEachIndexed { i, item ->
        if (i > 0) ListDivider()
        val at = SimpleDateFormat("d MMM, HH:mm", AppLanguage.current.locale).format(Date(item.updatedAtMillis))
        ListRow(
            item.title,
            subtitle = stringResource(if (item.isDone) R.string.archive_done else R.string.archive_open, at),
            icon = if (item.isDone) Icons.Rounded.CheckCircle else Icons.Rounded.PauseCircle,
            accent = if (item.isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
            tag = "archive_open_${item.id}",
            trailing = {
                IconButton(onClick = { onDelete(item.id) }, modifier = Modifier.testTag("archive_delete_${item.id}")) {
                    Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.archive_delete, item.title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            onClick = { onOpen(item.id) }
        )
    }
}
