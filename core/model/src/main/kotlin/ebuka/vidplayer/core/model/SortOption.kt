package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SortField(val label: String) {
    CREATED_AT("Date added"),
    LAST_VIEWED("Last viewed"),
    MODIFIED_AT("Modified"),
    NAME("Name"),
    SIZE("Size"),
    DURATION("Duration");

    fun directionLabel(direction: SortDirection): String = when (this) {
        CREATED_AT -> if (direction == SortDirection.DESC) "Newest first" else "Oldest first"
        LAST_VIEWED -> if (direction == SortDirection.DESC) "Recently watched" else "Oldest watched"
        MODIFIED_AT -> if (direction == SortDirection.DESC) "Recently changed" else "Least recent"
        NAME -> if (direction == SortDirection.ASC) "A to Z" else "Z to A"
        SIZE -> if (direction == SortDirection.DESC) "Largest first" else "Smallest first"
        DURATION -> if (direction == SortDirection.DESC) "Longest first" else "Shortest first"
    }
}

@Serializable
enum class SortDirection {
    ASC,
    DESC;

    fun toggled(): SortDirection = if (this == ASC) DESC else ASC
}
