package com.nomedia.gallery.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.data.FolderEntry
import com.nomedia.gallery.data.HiddenState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HideFolderScreen(
    path: String?,
    root: String?,
    folders: List<FolderEntry>,
    state: HiddenState,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onHideHere: () -> Unit,
    onUnhideHere: () -> Unit,
    onHide: (String) -> Unit,
    onUnhide: (String) -> Unit,
) {
    val canGoUp = path != null && root != null && path != root
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(path?.let { File(it).name.ifBlank { it } } ?: "Hide folder") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (canGoUp) onOpen(File(path!!).parent ?: root!!) else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                stateNote(state)?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                Button(
                    onClick = if (state == HiddenState.OWNED) onUnhideHere else onHideHere,
                    enabled = path != null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        if (state == HiddenState.OWNED) Icons.Outlined.Visibility else Icons.Outlined.FolderOff,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(primaryActionLabel(state))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            items(folders, key = { it.path }) { folder ->
                ListItem(
                    headlineContent = { Text(folder.name) },
                    supportingContent = {
                        Text(
                            buildString {
                                append(stateLabel(folder.state))
                                append(" · ${folder.mediaCount} items")
                                append(" · ${folder.childCount} folders")
                            },
                        )
                    },
                    leadingContent = {
                        Icon(
                            if (folder.state == HiddenState.OWNED) {
                                Icons.Outlined.FolderOff
                            } else {
                                Icons.Outlined.Folder
                            },
                            contentDescription = null,
                        )
                    },
                    trailingContent = {
                        when (folder.state) {
                            HiddenState.OWNED -> TextButton(onClick = { onUnhide(folder.path) }) {
                                Icon(
                                    Icons.Outlined.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("Unhide")
                            }

                            HiddenState.FOREIGN, HiddenState.BROKEN -> TextButton(
                                onClick = { onHide(folder.path) },
                            ) {
                                Icon(
                                    Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("Add")
                            }

                            HiddenState.NONE -> Unit
                        }
                    },
                    modifier = Modifier.clickable { onOpen(folder.path) },
                )
            }
        }
    }
}

private fun primaryActionLabel(state: HiddenState): String = when (state) {
    HiddenState.OWNED -> "Unhide this folder"
    HiddenState.FOREIGN -> "Add this folder to Hush"
    HiddenState.BROKEN -> "Repair this folder"
    HiddenState.NONE -> "Hide this folder"
}

private fun stateLabel(state: HiddenState): String = when (state) {
    HiddenState.OWNED -> "Hidden by Hush"
    HiddenState.FOREIGN -> "Hidden by another app"
    HiddenState.BROKEN -> "Needs repair"
    HiddenState.NONE -> "Visible to other apps"
}

private fun stateNote(state: HiddenState): String? = when (state) {
    HiddenState.OWNED -> "This folder has both .nomedia and .HiddenMedia."
    HiddenState.FOREIGN ->
        "Another app hid this folder with a .nomedia file, so Hush does not manage it yet."
    HiddenState.BROKEN ->
        "The .nomedia file is gone, so media apps can see this folder again even though Hush made it."
    HiddenState.NONE -> null
}
