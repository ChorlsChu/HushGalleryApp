package com.nomedia.gallery.data

enum class SortField(val label: String) {
    NAME("Name"),
    DATE_MODIFIED("Date modified"),
    DATE_CREATED("Date created"),
}

fun sortItems(
    items: List<MediaItem>,
    field: SortField,
    ascending: Boolean,
): List<MediaItem> {
    val byName = compareBy(String.CASE_INSENSITIVE_ORDER) { item: MediaItem -> item.name }
    val primary = when (field) {
        SortField.NAME -> byName
        SortField.DATE_MODIFIED -> compareBy<MediaItem> { it.lastModified }
        SortField.DATE_CREATED -> compareBy<MediaItem> { it.dateCreated }
    }
    val directed = if (ascending) primary else primary.reversed()
    // Name is the tie-breaker so the order is stable for equal dates.
    return items.sortedWith(if (field == SortField.NAME) directed else directed.then(byName))
}
