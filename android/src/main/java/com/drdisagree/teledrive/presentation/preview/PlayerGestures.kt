package com.drdisagree.teledrive.presentation.preview

import android.app.Activity
import android.media.AudioManager
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.drdisagree.teledrive.presentation.preview.player.AdjustmentHud
import com.drdisagree.teledrive.resources.Res
import com.drdisagree.teledrive.resources.player_toggle_controls
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Left half sets brightness, right half volume; the brightness override lives on the window, so it
 * reverts when the player leaves.
 */
@Composable
fun PlayerGestureArea(
    onTap: () -> Unit,
    onDoubleTapSeek: (forward: Boolean) -> Unit,
    onAdjustStart: () -> Unit,
    seekEnabled: Boolean,
    dragEnabled: Boolean,
    chromeVisible: Boolean,
    seekStepSeconds: Int = SEEK_STEP_SECONDS,
    onFastSpeedChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val tap by rememberUpdatedState(onTap)
    val seekCallback by rememberUpdatedState(onDoubleTapSeek)
    val seekAllowed by rememberUpdatedState(seekEnabled)
    val adjustStart by rememberUpdatedState(onAdjustStart)
    val fastSpeedCallback by rememberUpdatedState(onFastSpeedChanged)

    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val maxVolume = remember(audioManager) {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
    }

    var brightness by remember(activity) { mutableFloatStateOf(systemBrightness(activity)) }
    var volume by remember(audioManager) {
        mutableFloatStateOf(
            currentVolume(
                audioManager,
                maxVolume
            )
        )
    }
    var adjustment by remember { mutableStateOf<AdjustmentLevel?>(null) }
    var seekFeedback by remember { mutableStateOf<SeekFeedback?>(null) }
    var seekFeedbackTick by remember { mutableIntStateOf(0) }
    var fastForward2x by remember { mutableStateOf(false) }

    LaunchedEffect(chromeVisible) {
        if (chromeVisible) adjustment = null
    }

    LaunchedEffect(adjustment) {
        if (adjustment == null) return@LaunchedEffect
        delay(HUD_TIMEOUT_MS.milliseconds)
        adjustment = null
    }

    LaunchedEffect(seekFeedback?.tick) {
        if (seekFeedback == null) return@LaunchedEffect
        delay(HUD_TIMEOUT_MS.milliseconds)
        seekFeedback = null
    }

    val toggleControlsLabel = stringResource(Res.string.player_toggle_controls)

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .semantics {
                    onClick(label = toggleControlsLabel) {
                        tap()
                        true
                    }
                }
                .pointerInput(seekStepSeconds) {
                    detectTapGestures(
                        onTap = { tap() },
                        onDoubleTap = { offset ->
                            if (!seekAllowed) {
                                tap()
                                return@detectTapGestures
                            }
                            val forward = offset.x >= size.width / 2f
                            seekCallback(forward)
                            val sameDirection = seekFeedback?.forward == forward
                            val step = seekStepSeconds.coerceAtLeast(1)
                            val nextSeconds = if (sameDirection) {
                                (seekFeedback?.seconds ?: 0) + step
                            } else {
                                step
                            }
                            seekFeedbackTick++
                            seekFeedback = SeekFeedback(
                                forward = forward,
                                seconds = nextSeconds,
                                tick = seekFeedbackTick
                            )
                        }
                    )
                }
                .pointerInput(seekEnabled) {
                    if (!seekEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        val slop = viewConfiguration.touchSlop
                        var cancelledBeforeLongPress = false
                        val pressedAfterDelay = withTimeoutOrNull(450L) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val active = event.changes.firstOrNull { it.id == down.id }
                                if (active == null || !active.pressed) {
                                    cancelledBeforeLongPress = true
                                    break
                                }
                                if ((active.position - startPos).getDistance() > slop) {
                                    cancelledBeforeLongPress = true
                                    break
                                }
                            }
                            false
                        } ?: !cancelledBeforeLongPress

                        if (pressedAfterDelay) {
                            fastForward2x = true
                            fastSpeedCallback(true)
                            try {
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            } finally {
                                fastForward2x = false
                                fastSpeedCallback(false)
                            }
                        }
                    }
                }
                .pointerInput(dragEnabled, maxVolume) {
                    if (!dragEnabled) return@pointerInput

                    var onLeftHalf = false
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            onLeftHalf = offset.x < size.width / 2f
                            volume = currentVolume(audioManager, maxVolume)
                            adjustStart()
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val travel = (size.height * DRAG_RANGE).coerceAtLeast(1f)
                            val step = -dragAmount / travel

                            if (onLeftHalf) {
                                brightness = (brightness + step).coerceIn(MIN_BRIGHTNESS, 1f)
                                applyBrightness(activity, brightness)
                                adjustment = AdjustmentLevel(Adjustment.BRIGHTNESS, brightness)
                            } else {
                                volume = (volume + step).coerceIn(0f, 1f)
                                audioManager?.setStreamVolume(
                                    AudioManager.STREAM_MUSIC,
                                    (volume * maxVolume).roundToInt(),
                                    0
                                )
                                adjustment = AdjustmentLevel(Adjustment.VOLUME, volume)
                            }
                        }
                    )
                }
        )

        AnimatedVisibility(
            visible = adjustment != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            adjustment?.let { AdjustmentHud(it) }
        }

        AnimatedVisibility(
            visible = seekFeedback != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(if (seekFeedback?.forward == true) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 32.dp)
        ) {
            seekFeedback?.let { SeekHud(it) }
        }

        AnimatedVisibility(
            visible = fastForward2x,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "2x",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White
                )
            }
        }
    }
}

private data class SeekFeedback(
    val forward: Boolean,
    val seconds: Int,
    val tick: Int
)

@Composable
private fun SeekHud(feedback: SeekFeedback) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.68f))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = if (feedback.forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = if (feedback.forward) "+${feedback.seconds}s" else "-${feedback.seconds}s",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White
        )
    }
}

private fun currentVolume(audioManager: AudioManager?, maxVolume: Int): Float {
    val current = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
    return (current.toFloat() / maxVolume).coerceIn(0f, 1f)
}

private fun systemBrightness(activity: Activity?): Float {
    val override = activity?.window?.attributes?.screenBrightness ?: -1f
    if (override >= 0f) return override

    val resolver = activity?.contentResolver ?: return DEFAULT_BRIGHTNESS
    val value = runCatching {
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
    }.getOrNull() ?: return DEFAULT_BRIGHTNESS

    return (value / MAX_SYSTEM_BRIGHTNESS).coerceIn(0f, 1f)
}

private fun applyBrightness(activity: Activity?, value: Float) {
    val window = activity?.window ?: return
    window.attributes = window.attributes.apply { screenBrightness = value }
}

private const val DRAG_RANGE = 0.7f
private const val DEFAULT_BRIGHTNESS = 0.5f
private const val MAX_SYSTEM_BRIGHTNESS = 255f
private const val HUD_TIMEOUT_MS = 900L
private const val SEEK_STEP_SECONDS = 10
