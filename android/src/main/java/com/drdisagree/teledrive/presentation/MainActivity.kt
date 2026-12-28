package com.drdisagree.teledrive.presentation

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.drdisagree.teledrive.TeleDriveApplication
import com.drdisagree.teledrive.core.common.AppNotifications
import com.drdisagree.teledrive.core.common.NotificationTarget
import com.drdisagree.teledrive.core.files.PendingShare
import com.drdisagree.teledrive.core.media.PipController
import com.drdisagree.teledrive.domain.repository.SettingsRepository
import com.drdisagree.teledrive.presentation.platform.LauncherIconSwitcher
import com.drdisagree.teledrive.presentation.platform.ProvidePlatformActions
import com.drdisagree.teledrive.presentation.platform.ProvideTvFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/** BiometricPrompt requires a FragmentActivity. */
class MainActivity : FragmentActivity() {

    private val settingsRepository: SettingsRepository get() = GlobalContext.get().get()
    private val pipController: PipController get() = GlobalContext.get().get()
    private val sessionEpoch get() = (application as TeleDriveApplication).sessionEpoch

    /**
     * The launch theme can only name a static color, so the window is repainted with the theme's
     * color to hide the seam.
     */
    private fun applyWindowBackground() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return

        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val dark = nightMode == Configuration.UI_MODE_NIGHT_YES
        val scheme = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)

        window.setBackgroundDrawable(scheme.background.toArgb().toDrawable())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeScreenshotProtection() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                sessionEpoch
                    .flatMapLatest { settingsRepository.preferences }
                    .map { it.appLockEnabled || it.blockScreenCapture }
                    .distinctUntilChanged()
                    .collect { locked ->
                        if (locked) {
                            window.setFlags(
                                WindowManager.LayoutParams.FLAG_SECURE,
                                WindowManager.LayoutParams.FLAG_SECURE
                            )
                        } else {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        }

                        pipController.setSecureWindow(locked)
                    }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeLauncherIcon() {
        lifecycleScope.launch {
            sessionEpoch
                .flatMapLatest { epoch ->
                    settingsRepository.preferences
                        .map { it.launcherIcon }
                        .distinctUntilChanged()
                        .drop(if (epoch > 0) 1 else 0)
                }
                .distinctUntilChanged()
                .collect { icon ->
                    withContext(Dispatchers.IO) {
                        LauncherIconSwitcher.apply(applicationContext, icon)
                    }
                }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        pipController.enter(this)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipController.onModeChanged(isInPictureInPictureMode)
    }

    private val pendingShare: PendingShare get() = GlobalContext.get().get()

    private val notificationTarget = MutableStateFlow<NotificationTarget?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val shared = sharedUris(intent)
        val sharedText = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.getStringExtra(Intent.EXTRA_TEXT)

        pendingShare.offer(shared.map { it.toString() })
        pendingShare.offerText(sharedText)

        notificationTarget.value = when {
            shared.isNotEmpty() -> NotificationTarget(AppNotifications.DESTINATION_FILES)
            !sharedText.isNullOrBlank() -> NotificationTarget(AppNotifications.DESTINATION_NOTE)
            else -> targetOf(intent)
        }
    }

    private fun sharedUris(intent: Intent?): List<Uri> = when (intent?.action) {
        Intent.ACTION_SEND ->
            listOfNotNull(
                IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java
                )
            )

        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java
            ).orEmpty()

        else -> emptyList()
    }

    private fun targetOf(intent: Intent?): NotificationTarget? {
        val opened = intent?.takeIf { it.action == AppNotifications.ACTION_OPEN_DESTINATION }

        val chatId = opened
            ?.takeIf { it.hasExtra(AppNotifications.EXTRA_CHAT_ID) }
            ?.getLongExtra(AppNotifications.EXTRA_CHAT_ID, 0)

        return opened
            ?.getStringExtra(AppNotifications.EXTRA_DESTINATION)
            ?.let { NotificationTarget(it, chatId) }
    }

    private val Intent?.isFromHistory: Boolean
        get() = this != null && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

    private fun clearNotificationTarget() {
        notificationTarget.value = null
        intent?.removeExtra(AppNotifications.EXTRA_CHAT_ID)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        applyWindowBackground()
        observeScreenshotProtection()
        observeLauncherIcon()

        if (savedInstanceState != null || intent.isFromHistory) {
            intent?.removeExtra(AppNotifications.EXTRA_CHAT_ID)
        }

        handleIntent(intent)

        setContent {
            val epoch by sessionEpoch.collectAsStateWithLifecycle()
            key(epoch) {
                val sessionStoreOwner = remember(epoch) {
                    object : ViewModelStoreOwner {
                        override val viewModelStore: ViewModelStore = ViewModelStore()
                    }
                }
                DisposableEffect(sessionStoreOwner) {
                    onDispose { sessionStoreOwner.viewModelStore.clear() }
                }
                CompositionLocalProvider(LocalViewModelStoreOwner provides sessionStoreOwner) {
                    ProvideTvFocus {
                        ProvidePlatformActions {
                            TeleDriveApp(
                                pendingShare = pendingShare,
                                notificationTarget = notificationTarget.collectAsStateWithLifecycle().value,
                                onTargetHandled = ::clearNotificationTarget
                            )
                        }
                    }
                }
            }
        }
    }
}
