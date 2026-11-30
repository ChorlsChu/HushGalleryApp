package com.nomedia.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.data.MediaItem
import com.nomedia.gallery.data.SortField

/**
 * Grid of one album's photos and videos. Works for albums this app hid and for albums that are
 * still visible to other gallery apps; only the hide/unhide action differs.
 *
 * Touching and holding an item starts a multi-select, the same way the album cards do, and the
 * bar that appears moves the ticked files into another album.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaGridScreen(
    title: String,
    items: List<MediaItem>,
    sortField: SortField,
    sortAscending: Boolean,
    onSortChange: (SortField, Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenItem: (Int) -> Unit,
    onHide: (() -> Unit)? = null,
    onUnhide: (() -> Unit)? = null,
    selectedPaths: Set<String> = emptySet(),
    onToggleSelected: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onSetSelected: (Collection<String>) -> Unit = {},
    onMoveSelected: (() -> Unit)? = null,
    moving: Boolean = false,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    val selectionMode = selectedPaths.isNotEmpty()
    val allSelected = items.isNotEmpty() && selectedPaths.containsAll(items.map { it.path })

    // Back leaves selection mode before it leaves the album.
    BackHandler(enabled = selectionMode, onBack = onClearSelection)

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = { Text("${selectedPaths.size} selected") },
                    actions = {
                        TextButton(
                            onClick = {
                                onSetSelected(if (allSelected) emptyList() else items.map { it.path })
                            },
                        ) {
                            Text(if (allSelected) "None" else "All")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false },
                            ) {
                                SortField.entries.forEach { field ->
                                    DropdownMenuItem(
                                        text = { Text(field.label) },
                                        leadingIcon = {
                                            if (field == sortField) {
                                                Icon(Icons.Filled.Check, contentDescription = null)
                                            }
                                        },
                                        onClick = {
                                            onSortChange(field, sortAscending)
                                            sortMenuOpen = false
                                        },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Ascending") },
                                    leadingIcon = {
                                        if (sortAscending) {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        onSortChange(sortField, true)
                                        sortMenuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Descending") },
                                    leadingIcon = {
                                        if (!sortAscending) {
                                            Icon(Icons.Filled.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        onSortChange(sortField, false)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                        onHide?.let { hide ->
                            IconButton(onClick = hide) {
                                Icon(Icons.Outlined.VisibilityOff, contentDescription = "Hide album")
                            }
                        }
                        onUnhide?.let { unhide ->
                            IconButton(onClick = unhide) {
                                Icon(Icons.Outlined.Visibility, contentDescription = "Unhide folder")
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selectionMode && onMoveSelected != null) {
                Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = onMoveSelected,
                            enabled = !moving,
                        ) {
                            Icon(
                                Icons.Outlined.DriveFileMove,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                if (moving) "Moving…" else "Move to…",
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(118.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.path }) { index, item ->
                MediaCell(
                    item = item,
                    selected = item.path in selectedPaths,
                    selectionMode = selectionMode,
                    onClick = {
                        if (selectionMode) onToggleSelected(item.path) else onOpenItem(index)
                    },
                    onLongClick = { onToggleSelected(item.path) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaCell(
    item: MediaItem,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    // The buzz is what tells the user selection mode just started.
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        MediaThumb(item = item, modifier = Modifier.fillMaxSize())
        SelectionOutline(selected, Modifier.fillMaxSize(), shape)
        SelectionMark(selected, selectionMode)
    }
}
