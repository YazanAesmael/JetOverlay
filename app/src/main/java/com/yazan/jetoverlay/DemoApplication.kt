package com.yazan.jetoverlay

import android.app.Application
import androidx.compose.runtime.mutableStateListOf
import com.yazan.jetoverlay.api.OverlayEvent
import com.yazan.jetoverlay.api.OverlaySdk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** JetOverlay is configured once, when the app starts. */
class DemoApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Collect before anything is shown: events are not replayed.
        EventLog.start()
        DemoSetup.apply(this)
    }
}

/** The latest [OverlaySdk.events], newest first, for the log on the demo screen. */
object EventLog {

    data class Line(val kind: String, val id: String, val detail: String)

    val lines = mutableStateListOf<Line>()

    private const val MAX_LINES = 6
    private var started = false

    fun start() {
        if (started) return
        started = true
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            OverlaySdk.events.collect { event -> add(event.toLine()) }
        }
    }

    private fun add(line: Line) {
        // A drag sends many Moved events: keep one line per drag, with the latest position.
        val first = lines.firstOrNull()
        if (line.kind == "Moved" && first?.kind == "Moved" && first.id == line.id) {
            lines[0] = line
            return
        }
        lines.add(0, line)
        while (lines.size > MAX_LINES) lines.removeAt(lines.lastIndex)
    }

    private fun OverlayEvent.toLine(): Line = when (this) {
        is OverlayEvent.Shown -> Line("Shown", id, "")
        is OverlayEvent.Moved -> Line("Moved", id, "x $x, y $y")
        is OverlayEvent.Dismissed -> Line("Dismissed", id, if (byUser) "by the user" else "by the app")
        is OverlayEvent.Failed -> Line("Failed", id, reason.name)
    }
}
