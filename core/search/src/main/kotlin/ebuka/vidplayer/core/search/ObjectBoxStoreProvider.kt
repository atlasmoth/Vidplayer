package ebuka.vidplayer.core.search

import android.content.Context
import ebuka.vidplayer.core.data.local.vector.MyObjectBox
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import io.objectbox.Box
import io.objectbox.BoxStore

class ObjectBoxStoreProvider(
    private val context: Context,
) {
    @Volatile
    private var store: BoxStore? = null

    fun boxStore(): BoxStore {
        return store ?: synchronized(this) {
            store ?: MyObjectBox.builder()
                .androidContext(context.applicationContext)
                .name("vidplayer-vectors")
                .build()
                .also { store = it }
        }
    }

    fun vectorBox(): Box<VideoVectorEntity> = boxStore().boxFor(VideoVectorEntity::class.java)
}
