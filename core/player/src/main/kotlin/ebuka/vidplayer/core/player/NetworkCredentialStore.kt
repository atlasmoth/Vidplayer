package ebuka.vidplayer.core.player

import ebuka.vidplayer.core.model.NetworkCredentials
import java.util.concurrent.ConcurrentHashMap

class NetworkCredentialStore {
    private val byHost = ConcurrentHashMap<String, NetworkCredentials>()

    fun put(hostKey: String, credentials: NetworkCredentials) {
        val clean = hostKey.trim().lowercase()
        if (clean.isNotEmpty()) {
            byHost[clean] = credentials
        }
    }

    fun get(hostKey: String?): NetworkCredentials? {
        val clean = hostKey?.trim()?.lowercase() ?: return null
        return byHost[clean]
    }
}
