package com.nomedia.gallery.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One album the ticked photos and videos can be moved into. */
data class MoveDestination(
    val path: String,
    val name: String,
    /** Item count, plus whether the album is hidden or visible to other apps. */
    val subtitle: String,
    /** True when the album sits on a removable card, so a move across volumes is a copy. */
    val onRemovable: Boolean,
)

/**
 * Destination picker for "Move to…". Lists every album except the one being viewed, because an
 * album is a folder and moving a file into itself is a no-op.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToDialog(
    destinations: List<MoveDestination>,
    itemCount: Int,
    onDismiss: () -> Unit,
    onPick: (MoveDestination) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (itemCount == 1) "Move 1 item" else "Move $itemCount items")
        },
        text = {
            if (destinations.isEmpty()) {
                Text("There is no other album to move into yet.")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(destinations, key = { it.path }) { destination ->
                        ListItem(
                            headlineContent = { Text(destination.name, maxLines = 1) },
                            supportingContent = { Text(destination.subtitle, maxLines = 1) },
                            leadingContent = {
                                Icon(Icons.Outlined.Folder, contentDescription = null)
                            },
                            trailingContent = {
                                if (destination.onRemovable) StorageBadge()
                            },
                            modifier = Modifier
                                .clickable { onPick(destination) }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
