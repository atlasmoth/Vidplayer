package ebuka.vidplayer.core.navigation

import android.content.Intent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.BackStackMatcher
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.invoke

class Navigator(
    private val startDestination: NavKey,
    private val deepLinkMatchers: List<BackStackMatcher<*, NavKey>>,
) {
    val backStack: SnapshotStateList<NavKey> = mutableStateListOf(startDestination)

    fun goTo(destination: NavKey) {
        if (backStack.lastOrNull() == destination) return
        backStack.add(destination)
    }

    fun replaceTop(destination: NavKey) {
        if (backStack.isEmpty()) {
            backStack.add(destination)
        } else {
            backStack[backStack.lastIndex] = destination
        }
    }

    fun popToRoot(root: NavKey = startDestination) {
        backStack.clear()
        backStack.add(root)
    }

    fun goBack(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun handleDeepLink(intent: Intent?): Boolean {
        if (intent == null) return false
        if (intent.data == null && intent.action != Intent.ACTION_VIEW) return false

        val matchResult = runCatching {
            val request = DeepLinkRequest(intent)
            deepLinkMatchers
                .mapNotNull { matcher -> runCatching { matcher.match(request) }.getOrNull() }
                .maxOrNull()
        }.getOrNull() ?: return false

        if (matchResult.backStack.isEmpty()) return false
        backStack.clear()
        backStack.addAll(matchResult.backStack)
        return true
    }
}
