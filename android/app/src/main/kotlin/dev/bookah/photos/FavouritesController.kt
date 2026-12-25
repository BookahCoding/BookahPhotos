package dev.bookah.photos

import android.app.Application
import dev.bookah.photos.data.FavouritesApi
import dev.bookah.photos.data.FavouritesFlush
import dev.bookah.photos.data.PendingFavourite
import dev.bookah.photos.data.PendingFavouritesStore
import dev.bookah.photos.data.Session
import dev.bookah.photos.data.SnapshotSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import java.io.File

sealed interface FavouritesMessage {
    /** Nextcloud refused these changes: the hearts go back to what Nextcloud has. */
    data class NotSaved(val count: Int) : FavouritesMessage
    /** Kept on the phone and sent when Nextcloud can be reached. */
    data object Waiting : FavouritesMessage
}

/**
 * Favourites the reader sets or clears. Each change is saved on the phone first and shown at once, then sent to Nextcloud (the file's favourite flag);
 * if there is no connection it waits and is sent later (when the app starts, after a refresh, or on the next change). Photos that exist only on this phone
 * (negative ids) are not in Nextcloud and cannot be favourites there.
 */
class FavouritesController(
    app: Application,
    private val scope: CoroutineScope,
    private val http: OkHttpClient,
    private val session: () -> Session?,
    private val pathsOf: suspend (LongArray) -> Map<Long, String>,
    private val roots: suspend () -> List<String>,
    private val onConfirmed: () -> Unit,
) {
    private val store = PendingFavouritesStore(File(app.filesDir, "favourites-pending.txt"))
    private val flushLock = Mutex()
    private val _pending = MutableStateFlow<List<PendingFavourite>>(emptyList())
    /** Changes Nextcloud has not confirmed yet; shown on top of Nextcloud's own list. */
    val pending: StateFlow<List<PendingFavourite>> = _pending.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            _pending.value = store.all()
            flushNow()
        }
    }

    private val _message = MutableStateFlow<FavouritesMessage?>(null)
    /** Something the reader should know about a favourite; null when there is nothing to say. */
    val message: StateFlow<FavouritesMessage?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }

    fun set(ids: LongArray, on: Boolean) {
        scope.launch(Dispatchers.IO) {
            val real = ids.filter { it > 0 }
            val paths = pathsOf(real.toLongArray())
            val known = real.mapNotNull { id -> paths[id]?.let { PendingFavourite(id, it, on) } }
            store.set(known)
            _pending.value = store.all()
            flushNow(asked = true, unknown = real.size - known.size)
        }
    }

    fun flush() {
        scope.launch(Dispatchers.IO) { flushNow() }
    }

    /** [asked]: the reader just tapped a heart, so waiting for a connection is worth a word; a try in the background only speaks up when a change is lost. */
    private suspend fun flushNow(asked: Boolean = false, unknown: Int = 0) = flushLock.withLock {
        if (unknown > 0) _message.value = FavouritesMessage.NotSaved(unknown)
        val s = session() ?: return@withLock
        val items = store.all()
        if (items.isEmpty()) return@withLock
        val api = FavouritesApi(http, s, roots())
        val finished = ArrayList<PendingFavourite>()
        try {
            val report = FavouritesFlush.run(items) { item -> api.set(item.path, item.on).also { if (it !is FavouritesApi.Outcome.Failed) finished.add(item) } }
            if (report.refused + unknown > 0) _message.value = FavouritesMessage.NotSaved(report.refused + unknown)
            else if (asked && report.waiting > 0) _message.value = FavouritesMessage.Waiting
        } catch (e: SnapshotSync.UnauthorizedException) {
            // the sign-in ended: the changes stay on the phone for the next sign-in
            if (asked) _message.value = FavouritesMessage.Waiting
        }
        if (finished.isNotEmpty()) {
            store.remove(finished)
            _pending.value = store.all()
            onConfirmed()                                                          // read Nextcloud's list again so the phone shows what the server has
        }
    }

    /** Sign-out: forget unsent changes (they belong to this account). */
    suspend fun clear() {
        store.clear()
        _pending.value = emptyList()
        _message.value = null
    }
}
