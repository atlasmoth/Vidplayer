package ebuka.vidplayer.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.designsystem.theme.VidplayerTheme
import ebuka.vidplayer.core.model.PlayerPreferences
import ebuka.vidplayer.core.navigation.Navigator
import ebuka.vidplayer.core.player.MiniPlayerCoordinator
import ebuka.vidplayer.core.player.PipController
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.feature.library.api.LibraryKey
import ebuka.vidplayer.feature.player.api.PlayerKey
import org.koin.android.ext.android.inject
import org.koin.android.scope.AndroidScopeComponent
import org.koin.androidx.compose.navigation3.getEntryProvider
import org.koin.androidx.scope.activityRetainedScope
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.component.KoinComponent
import org.koin.core.scope.Scope

@OptIn(KoinExperimentalAPI::class)
class MainActivity : FragmentActivity(), AndroidScopeComponent, KoinComponent {

    override val scope: Scope by activityRetainedScope()
    private val navigator: Navigator by inject()
    private val preferencesRepository: PreferencesRepository by inject()
    private val miniPlayerCoordinator: MiniPlayerCoordinator by inject()
    private val pipController: PipController by inject()
    private val visualIndexCoordinator: VisualIndexCoordinator by inject()
    private val vidplayerLinkBridge: VidplayerLinkBridge by inject()

    private val notificationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        pipController.setInPipMode(isInPictureInPictureMode)
        addOnPictureInPictureModeChangedListener { info ->
            pipController.setInPipMode(info.isInPictureInPictureMode)
        }

        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = PlayerPreferences(),
            )

            VidplayerTheme(dynamicColor = prefs.dynamicColor) {
                Box(modifier = Modifier.fillMaxSize()) {
                    NavDisplay(
                        backStack = navigator.backStack,
                        modifier = Modifier.fillMaxSize(),
                        onBack = {
                            if (!navigator.goBack()) {
                                finish()
                            }
                        },
                        transitionSpec = {
                            fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(130, easing = FastOutSlowInEasing))
                        },
                        popTransitionSpec = {
                            fadeIn(tween(150, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(100, easing = FastOutSlowInEasing))
                        },
                        predictivePopTransitionSpec = {
                            fadeIn(tween(150, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(100, easing = FastOutSlowInEasing))
                        },
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                        entryProvider = getEntryProvider(),
                    )

                    val isOnPlayerScreen = navigator.backStack.lastOrNull() is PlayerKey
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        vidplayerLinkBridge.incomingHandoffs.collect { req ->
                            val key = when {
                                !req.videoId.isNullOrBlank() -> PlayerKey(
                                    videoId = req.videoId!!,
                                    startPositionMs = req.positionMs.takeIf { it > 0L },
                                )
                                !req.streamUrl.isNullOrBlank() -> PlayerKey(
                                    externalUri = req.streamUrl,
                                    startPositionMs = req.positionMs.takeIf { it > 0L },
                                )
                                else -> null
                            }
                            if (key != null) {
                                navigator.goTo(key)
                            }
                        }
                    }
                    androidx.compose.runtime.LaunchedEffect(isOnPlayerScreen) {
                        if (!isOnPlayerScreen) {
                            pipController.reset(this@MainActivity)
                        }
                    }
                    FloatingMiniPlayerHost(
                        coordinator = miniPlayerCoordinator,
                        visible = !isOnPlayerScreen,
                        onExpand = { video ->
                            navigator.goTo(PlayerKey(videoId = video.id, sourceId = video.sourceId))
                        },
                    )
                }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pipController.shouldAutoEnter() && !isInPictureInPictureMode) {
            pipController.enterPip(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val incomingImageUri = extractIncomingImageUri(intent)
        if (incomingImageUri != null) {
            navigator.popToRoot(LibraryKey())
            visualIndexCoordinator.submitExternalImageSearch(incomingImageUri)
            return
        }
        navigator.handleDeepLink(intent)
    }

    private fun extractIncomingImageUri(intent: Intent): Uri? {
        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return null
                val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
                if (mime?.startsWith("image/") == true) uri else null
            }
            Intent.ACTION_SEND -> {
                val mime = intent.type
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: return null
                val resolvedMime = mime ?: runCatching { contentResolver.getType(uri) }.getOrNull()
                if (resolvedMime?.startsWith("image/") == true) uri else null
            }
            else -> null
        }
    }
}
