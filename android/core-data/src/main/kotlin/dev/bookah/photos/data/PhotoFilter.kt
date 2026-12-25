package dev.bookah.photos.data

/** What Search is narrowed to: every part that is set must hold. The person and the place bring the photos the index found for them. */
data class PhotoFilter(val person: Person? = null, val place: Place? = null, val year: Int? = null, val month: Int? = null, val kind: Kind = Kind.Any) {
    enum class Kind { Any, Photos, Videos }

    val isActive: Boolean get() = person != null || place != null || year != null || kind != Kind.Any

    /** Positions in [lib] that fit, in library order. */
    fun positions(lib: LibraryIndex): IntArray {
        val ofPerson = person?.assetIds?.toHashSet()
        val ofPlace = place?.assetIds?.toHashSet()
        return lib.indicesWhere { i ->
            (year == null || (lib.day[i] / 10_000 == year && (month == null || lib.day[i] / 100 % 100 == month))) &&
                (kind == Kind.Any || lib.isVideo(i) == (kind == Kind.Videos)) &&
                (ofPerson == null || lib.ids[i] in ofPerson) && (ofPlace == null || lib.ids[i] in ofPlace)
        }
    }
}
