package com.yazan.jetoverlay.internal

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import android.view.View
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources

/**
 * The languages overlays are shown in: the app's own. The user can change them while overlays are on screen, by
 * picking a language for the app alone (Android 13+); the overlay service updates them on every configuration change.
 */
internal object OverlayLanguage {

    /** The app's current languages, or null before the service has started. */
    val languages: MutableState<LocaleList?> = mutableStateOf(null)

    /** Reads the app's languages from [context]; returns whether they changed. */
    fun update(context: Context): Boolean {
        val current = context.resources.configuration.locales
        if (languages.value == current) return false
        languages.value = current
        return true
    }
}

/**
 * Shows [content] in the app's current languages, so the library's texts and `stringResource` in overlay content follow
 * a change while the overlay is on screen. The content keeps its state: only the context, configuration and resources
 * it reads change, and the rest of the configuration still follows the window.
 */
@Composable
internal fun InAppLanguage(content: @Composable () -> Unit) {
    val base = LocalContext.current
    val configuration = LocalConfiguration.current
    val languages = OverlayLanguage.languages.value ?: configuration.locales
    // The window's configuration, which the window context's resources follow, is what LocalConfiguration holds.
    val context = remember(base, configuration, languages) {
        if (configuration.locales == languages) {
            base
        } else {
            base.createConfigurationContext(Configuration().apply { setLocales(languages) })
        }
    }
    val localized = remember(configuration, languages) {
        if (configuration.locales == languages) {
            configuration
        } else {
            Configuration(configuration).apply { setLocales(languages) }
        }
    }
    // stringResource reads LocalResources; the context, configuration and resources are provided together.
    CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides localized,
        LocalResources provides context.resources,
        content = content,
    )
}

/** Tells accessibility services that everything in this view may have changed, so they read it again. */
internal fun View.reportAccessibilityContentChanged() {
    parent?.notifySubtreeAccessibilityStateChanged(this, this, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)
}
