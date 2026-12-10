package com.yazan.jetoverlay.internal

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.RequiresApi

/**
 * The display that overlay windows live on, and the context and window manager to add them with.
 *
 * On Android 11+ this is a window context for overlay windows on the default display. Its size, insets and density
 * follow the display itself, even when the app's own activity is locked to one orientation, and it is the context
 * Android expects windows to be added with. Older versions use the service's context and the real display metrics.
 *
 * A window context takes its configuration from the display, so it misses a language the user chose for the app
 * alone (Android 13+). The views get [context], which adds the app's languages on top of the window context.
 */
internal class OverlayDisplay(service: Context) {

    /** The window context: its window manager adds the windows, and its configuration follows the display. */
    private val windowContext: Context = createWindowContext(service)

    /** Create overlay views with this context: the window context, in the app's own languages. */
    val context: Context = withAppLanguages(windowContext, service)

    val windowManager: WindowManager = windowContext.getSystemService(WindowManager::class.java)

    private val displayManager: DisplayManager = service.getSystemService(DisplayManager::class.java)
    private var listener: DisplayManager.DisplayListener? = null
    private var callbacks: ComponentCallbacks? = null

    /** The display's size, safe area and density right now. */
    fun geometry(): ScreenGeometry {
        val density = windowContext.resources.displayMetrics.density
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) geometryApi30(density) else legacyGeometry(density)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun geometryApi30(density: Float): ScreenGeometry {
        val metrics = windowManager.maximumWindowMetrics
        val bounds = metrics.bounds
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        val screen = PixelArea(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val safe = PixelArea(
            left = bounds.left + insets.left,
            top = bounds.top + insets.top,
            right = bounds.right - insets.right,
            bottom = bounds.bottom - insets.bottom,
        )
        return ScreenGeometry(screen, safe, density)
    }

    /**
     * Before Android 11 there is no API for the insets of a window that is not laid out yet, so the system bar
     * sizes come from the framework's own dimensions: the status bar at the top, and the navigation bar at the
     * bottom in portrait or on the right in landscape, where phones of that era put it.
     */
    @Suppress("DEPRECATION")
    private fun legacyGeometry(density: Float): ScreenGeometry {
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        val screen = PixelArea(0, 0, metrics.widthPixels, metrics.heightPixels)
        val statusBar = systemDimension("status_bar_height")
        val navigationBar = systemDimension("navigation_bar_height")
        val portrait = metrics.heightPixels >= metrics.widthPixels
        val safe = PixelArea(
            left = 0,
            top = statusBar,
            right = metrics.widthPixels - if (portrait) 0 else navigationBar,
            bottom = metrics.heightPixels - if (portrait) navigationBar else 0,
        )
        return ScreenGeometry(screen, safe, density)
    }

    @SuppressLint("DiscouragedApi", "InternalInsetResource") // The only source of these sizes before Android 11.
    private fun systemDimension(name: String): Int {
        val resources = Resources.getSystem()
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id != 0) resources.getDimensionPixelSize(id) else 0
    }

    /**
     * Calls [onChange] whenever the default display may have changed: rotation, resolution or density. Both the
     * display listener and the window context's configuration callback are used, because either can arrive first;
     * [onChange] should compare [geometry] with what it had and ignore calls where nothing changed.
     */
    fun startListening(handler: Handler, onChange: () -> Unit) {
        stopListening()
        val newCallbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = onChange()

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }
        windowContext.registerComponentCallbacks(newCallbacks)
        callbacks = newCallbacks
        val newListener = object : DisplayManager.DisplayListener {
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) onChange()
            }

            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
        }
        displayManager.registerDisplayListener(newListener, handler)
        listener = newListener
    }

    fun stopListening() {
        listener?.let { displayManager.unregisterDisplayListener(it) }
        listener = null
        callbacks?.let { windowContext.unregisterComponentCallbacks(it) }
        callbacks = null
    }

    private companion object {
        fun createWindowContext(service: Context): Context {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return service
            val display = service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?: return service
            return service.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        }

        /**
         * [windowContext] with the languages of [app] when they differ. Only the locales are overridden, so the rest
         * of the configuration still follows the window, and the derived context keeps the window's token.
         */
        fun withAppLanguages(windowContext: Context, app: Context): Context {
            val languages = app.resources.configuration.locales
            val same = windowContext === app || windowContext.resources.configuration.locales == languages
            if (same) return windowContext
            val override = Configuration().apply { setLocales(languages) }
            return windowContext.createConfigurationContext(override)
        }
    }
}
