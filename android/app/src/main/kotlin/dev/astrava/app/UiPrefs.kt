package dev.astrava.app

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

/** Interface preferences kept on this device. They change presentation only. */
internal class UiPrefs(context: Context) {
    private val store = context.getSharedPreferences("astra_ui", Context.MODE_PRIVATE)
    private val systemAnimates =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    var animations by mutableStateOf(store.getBoolean("animations", true))
        private set
    var haptics by mutableStateOf(store.getBoolean("haptics", true))
        private set

    /** Android's "remove animations" setting always wins. */
    val motion: Boolean get() = animations && systemAnimates

    fun updateAnimations(on: Boolean) {
        animations = on
        store.edit().putBoolean("animations", on).apply()
    }

    fun updateHaptics(on: Boolean) {
        haptics = on
        store.edit().putBoolean("haptics", on).apply()
    }
}

internal val LocalUiPrefs = staticCompositionLocalOf<UiPrefs?> { null }

@Composable
internal fun motionEnabled(): Boolean = LocalUiPrefs.current?.motion ?: true

/** A short tick for taps, honoring both the app and the system haptic settings. */
@Composable
internal fun rememberTapFeedback(): () -> Unit {
    val view = LocalView.current
    val prefs = LocalUiPrefs.current
    return remember(view, prefs) {
        {
            if (prefs?.haptics != false) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }
}

/** Lifts content into place when a page opens; [order] staggers neighbours. */
@Composable
internal fun Modifier.entrance(order: Int = 0): Modifier {
    val motion = motionEnabled()
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(340, delayMillis = order * 70)) }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 20.dp.toPx()
    }
}
