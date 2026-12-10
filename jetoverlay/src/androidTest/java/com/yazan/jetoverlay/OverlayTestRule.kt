package com.yazan.jetoverlay

import android.app.ActivityManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.yazan.jetoverlay.api.OverlayDismissConfig
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlayLimitConfig
import com.yazan.jetoverlay.api.OverlayNotificationConfig
import com.yazan.jetoverlay.api.OverlayPositionConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.AndroidLogger
import com.yazan.jetoverlay.api.OverlayLogger
import com.yazan.jetoverlay.service.OverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.rules.ExternalResource
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shared setup for device tests: grants the overlay and notification permissions to the test package, resets and
 * initialises the SDK with a recording content factory, and cleans up so the service is stopped after each test.
 *
 * Overlay content is a 64 dp magenta square that counts taps, except for ids starting with `fixed`, whose content
 * fills the window so the window size can be measured. Tapping an overlay whose id starts with `closable` hides it
 * from inside its own click handler, like a close button.
 */
class OverlayTestRule(
    private val dismissConfig: OverlayDismissConfig = OverlayDismissConfig(),
    private val positionConfig: OverlayPositionConfig = OverlayPositionConfig(),
    private val notificationConfig: OverlayNotificationConfig = OverlayNotificationConfig(),
    private val limitConfig: OverlayLimitConfig = OverlayLimitConfig(),
) : ExternalResource() {

    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val context: Context = instrumentation.targetContext

    /** The Compose host view of each overlay, by id, set once its content has been laid out. */
    val hosts = ConcurrentHashMap<String, View>()

    /** The payload each overlay's content was last composed with, by id. */
    val composedPayloads = ConcurrentHashMap<String, Any>()

    /** How many times overlay content has entered the composition (a new window means a new composition). */
    val compositions = AtomicInteger()

    /** Taps that reached overlay content, by id. */
    val taps = ConcurrentHashMap<String, AtomicInteger>()

    /** Everything the SDK logged during the test (also forwarded to logcat). */
    val logged = CopyOnWriteArrayList<String>()

    /** Every event [OverlaySdk.events] sent during the test, in order. */
    val events = CopyOnWriteArrayList<OverlayEvent>()

    private var eventScope: CoroutineScope? = null

    override fun before() {
        allowOverlays(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        }
        waitUntil("service stopped before the test") { !isServiceRunning() }
        OverlaySdk.resetForTesting()
        OverlaySdk.logger = RecordingLogger(logged)
        // Subscribe before the test runs: events are not replayed.
        eventScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined).also { scope ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) { OverlaySdk.events.collect { events += it } }
        }
        OverlaySdk.clearSavedPositions(context)
        OverlaySdk.initialize(notificationConfig = notificationConfig, dismissConfig = dismissConfig, positionConfig = positionConfig, limitConfig = limitConfig, factory = { modifier, id, payload ->
            val view = LocalView.current
            DisposableEffect(Unit) {
                compositions.incrementAndGet()
                onDispose { }
            }
            SideEffect { composedPayloads[id] = payload ?: NO_PAYLOAD }
            val size = if (id.startsWith("fixed")) Modifier.fillMaxSize() else Modifier.size(64.dp)
            Box(
                modifier
                    .then(size)
                    .background(Color.Magenta)
                    .clickable {
                        taps.getOrPut(id) { AtomicInteger() }.incrementAndGet()
                        if (id.startsWith("closable")) OverlaySdk.hide(id)
                    }
                    .onGloballyPositioned { hosts[id] = view }
            )
        })
    }

    override fun after() {
        allowOverlays(true)
        OverlaySdk.activeOverlays.value.keys.forEach { OverlaySdk.hide(it) }
        // The tests check that the service stops by itself; here a leftover service must not leak into the next test.
        if (!waitFor(5_000) { !isServiceRunning() }) {
            context.stopService(android.content.Intent(context, OverlayService::class.java))
            waitUntil("leftover service stopped") { !isServiceRunning() }
        }
        eventScope?.cancel()
        OverlaySdk.clearSavedPositions(context)
        OverlaySdk.resetForTesting()
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean =
        runCatching { waitUntil("condition", timeoutMs, condition) }.isSuccess

    fun allowOverlays(allow: Boolean) {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW ${if (allow) "allow" else "deny"}")
        waitUntil("overlay permission ${if (allow) "granted" else "revoked"}") {
            Settings.canDrawOverlays(context) == allow
        }
    }

    /** Waits until the overlay's content is laid out in an attached window, and returns that window's root view. */
    fun waitForWindow(id: String): View {
        waitUntil("overlay '$id' laid out") { hosts[id] != null }
        val root = hosts.getValue(id).rootView
        waitUntil("overlay '$id' attached") { onMain { root.isAttachedToWindow } }
        return root
    }

    fun isAttached(view: View): Boolean = onMain { view.isAttachedToWindow }

    fun windowParams(view: View): WindowManager.LayoutParams = onMain {
        WindowManager.LayoutParams().apply { copyFrom(view.layoutParams as WindowManager.LayoutParams) }
    }

    /** Centre of the view on screen, in pixels. */
    fun centreOnScreen(view: View): Pair<Float, Float> = onMain {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        (location[0] + view.width / 2f) to (location[1] + view.height / 2f)
    }

    @Suppress("DEPRECATION") // Still returns the caller's own services, which is all this needs.
    fun isServiceRunning(): Boolean {
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getRunningServices(Int.MAX_VALUE).any {
            it.service.packageName == context.packageName && it.service.className == OverlayService::class.java.name
        }
    }

    /** One of our windows as the window manager reports it. [frame] is in screen pixels. */
    data class SystemWindow(val gravity: String, val visible: Boolean, val frame: Rect?)

    /** Our windows as the window manager reports them. */
    fun systemWindows(): List<SystemWindow> {
        val result = mutableListOf<SystemWindow>()
        var gravity: String? = null
        var visible: Boolean? = null
        var frame: Rect? = null
        var ours = false
        fun flush() {
            if (ours && gravity != null && visible != null) result += SystemWindow(gravity!!, visible!!, frame)
        }
        for (line in shell("dumpsys window windows").lines()) {
            val header = Regex("""^\s*Window #\d+ Window\{\w+ u0 ([^}]*)\}:""").find(line)
            if (header != null) {
                flush()
                ours = header.groupValues[1] == context.packageName
                gravity = null
                visible = null
                frame = null
                continue
            }
            if (!ours) continue
            if ("mAttrs=" in line) gravity = Regex("""gr=([A-Z_ ]+?)(?: sim=| ty=| fmt=|$)""").find(line)?.groupValues?.get(1)?.trim()
            Regex("""mViewVisibility=0x(\w+)""").find(line)?.let { visible = it.groupValues[1] == "0" }
            if (frame == null) {
                Regex("""(?:^|\s)frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]""").find(line)?.let { m ->
                    val (l, t, r, b) = m.destructured
                    frame = Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
                }
            }
        }
        flush()
        return result
    }

    /** The dismiss target's window (the bottom-centre one), if it exists. */
    fun dismissTargetWindow(): SystemWindow? = systemWindows().firstOrNull { it.gravity.startsWith("BOTTOM") }

    /** True if the dismiss target (the bottom-centre window) is currently visible. */
    fun dismissTargetVisible(): Boolean = dismissTargetWindow()?.visible == true

    /** Where the dismiss target is drawn on screen, as the window manager reports it. */
    fun dismissTargetFrame(): Rect {
        var frame: Rect? = null
        waitUntil("dismiss target window laid out") {
            frame = dismissTargetWindow()?.frame?.takeIf { it.width() > 0 && it.height() > 0 }
            frame != null
        }
        return frame!!
    }

    /** The view's rectangle on screen, in pixels. */
    fun rectOnScreen(view: View): Rect = onMain {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)
    }

    /** The part of the screen not covered by system bars or a cutout, in screen pixels. */
    fun safeArea(): Rect = onMain {
        val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
            android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
        )
        Rect(
            metrics.bounds.left + insets.left,
            metrics.bounds.top + insets.top,
            metrics.bounds.right - insets.right,
            metrics.bounds.bottom - insets.bottom,
        )
    }

    /** Pixels per dp. */
    val density: Float get() = context.resources.displayMetrics.density

    /**
     * Presses at ([fromX], [fromY]) and moves the finger to ([toX], [toY]) in [steps] moves [stepMs] apart, keeping
     * it down. Returns the function that lifts the finger.
     */
    fun pressAndMove(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        steps: Int = 30,
        stepMs: Long = 16,
    ): () -> Unit {
        val downTime = SystemClock.uptimeMillis()
        inject(downTime, downTime, MotionEvent.ACTION_DOWN, fromX, fromY)
        var x = fromX
        var y = fromY
        for (i in 1..steps) {
            x = fromX + (toX - fromX) * i / steps
            y = fromY + (toY - fromY) * i / steps
            SystemClock.sleep(stepMs)
            inject(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y)
        }
        return { inject(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y) }
    }

    fun tap(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        inject(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)
        SystemClock.sleep(50)
        inject(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y)
    }

    private fun inject(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            check(instrumentation.uiAutomation.injectInputEvent(event, true)) { "could not inject $event" }
        } finally {
            event.recycle()
        }
    }

    fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use { fd ->
            ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().decodeToString() }
        }

    fun waitUntil(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!condition()) {
            if (SystemClock.uptimeMillis() > deadline) throw AssertionError("Timed out waiting for: $what")
            SystemClock.sleep(50)
        }
    }

    /** Records log lines for assertions and forwards them to logcat. */
    private class RecordingLogger(private val lines: MutableList<String>) : OverlayLogger {
        override fun debug(message: String) {
            lines += "D $message"
            AndroidLogger.debug(message)
        }

        override fun warn(message: String, throwable: Throwable?) {
            lines += "W $message${throwable?.let { " | $it" } ?: ""}"
            AndroidLogger.warn(message, throwable)
        }

        override fun error(message: String, throwable: Throwable?) {
            lines += "E $message${throwable?.let { " | $it" } ?: ""}"
            AndroidLogger.error(message, throwable)
        }
    }

    companion object {
        /** Stored in [composedPayloads] when content is composed with a null payload. */
        val NO_PAYLOAD = Any()
    }
}
