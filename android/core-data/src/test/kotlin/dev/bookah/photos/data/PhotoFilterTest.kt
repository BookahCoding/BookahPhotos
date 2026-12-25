package dev.bookah.photos.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFilterTest {
    private fun row(id: Long, day: Int, video: Boolean = false) = AssetRow(id, day, id, if (video) LibraryIndex.FLAG_VIDEO else 0, null, 0, false)
    private val lib = LibraryIndex.build(listOf(row(9, 0), row(1, 20230714), row(2, 20240701), row(3, 20240702, video = true), row(4, 20240815), row(-5, 20240816)))
    private val anna = Person(1, "Anna", -1, -1, FloatArray(4), longArrayOf(1, 3, 4, 77))
    private val beach = Place(1, "Beach", null, null, 0.0, 0.0, longArrayOf(2, 3))
    private fun ids(f: PhotoFilter) = f.positions(lib).map { lib.ids[it] }

    @Test fun `each part narrows, together they all must hold`() {
        assertEquals(listOf(2L, 3L, 4L, -5L), ids(PhotoFilter(year = 2024)))
        assertEquals(listOf(2L, 3L), ids(PhotoFilter(year = 2024, month = 7)))
        assertEquals(listOf(3L), ids(PhotoFilter(kind = PhotoFilter.Kind.Videos)))
        assertEquals(listOf(1L, 3L, 4L), ids(PhotoFilter(person = anna)))
        assertEquals(listOf(3L), ids(PhotoFilter(person = anna, place = beach)))
        assertEquals(emptyList<Long>(), ids(PhotoFilter(person = anna, place = beach, kind = PhotoFilter.Kind.Photos)))
    }

    @Test fun `an empty filter keeps everything, also photos without a date`() {
        assertFalse(PhotoFilter().isActive); assertEquals(6, ids(PhotoFilter()).size); assertTrue(PhotoFilter(year = 2024).isActive)
    }
}
