package com.yazan.jetoverlay

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.ui.theme.Brand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A team in the made-up match. */
data class Team(val name: String, val code: String, val color: Long)

/** The live score card's payload. Each [next] is two minutes later; the goals are scripted so every run is the same. */
data class Match(
    val home: Team,
    val away: Team,
    val minute: Int = 0,
    val homeGoals: Int = 0,
    val awayGoals: Int = 0,
    val lastGoal: String? = null,
) {
    val finished: Boolean get() = minute >= FULL_TIME

    fun next(): Match {
        if (finished) return this
        val now = (minute + STEP).coerceAtMost(FULL_TIME)
        val goal = goals.entries.firstOrNull { it.key in (minute + 1)..now } ?: return copy(minute = now)
        val scorer = if (goal.value) home else away
        return copy(
            minute = now,
            homeGoals = homeGoals + if (goal.value) 1 else 0,
            awayGoals = awayGoals + if (goal.value) 0 else 1,
            lastGoal = "${goal.key}' Goal, ${scorer.name}",
        )
    }

    companion object {
        const val FULL_TIME = 90
        private const val STEP = 2

        /** Minute to whether the home side scores. */
        private val goals = mapOf(14 to true, 37 to false, 58 to true, 81 to true)

        val kickOff = Match(
            home = Team("Harbor City", "HBC", 0xFF38BDF8),
            away = Team("Northvale", "NVL", 0xFFF472B6),
        )
    }
}

/** Shows the score card and moves the match on every second with [OverlaySdk.update]. */
object LiveScore {
    const val ID = "live_score"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null

    fun show(context: Context) {
        val config = OverlayConfig(
            id = ID,
            initialX = 0,
            initialY = context.px(16),
            shadow = DemoSetup.shadow(RoundedCornerShape(20.dp)),
        )
        OverlaySdk.show(context, config, payload = Match.kickOff)
        ticker?.cancel()
        ticker = scope.launch {
            var match = Match.kickOff
            while (!match.finished) {
                delay(1_000)
                match = match.next()
                // update() returns false once the card is gone (closed by the user or hidden): then stop.
                if (!OverlaySdk.update(ID, match)) break
            }
        }
    }

    fun hide() {
        ticker?.cancel()
        OverlaySdk.hide(ID)
    }
}

/** A dark scoreboard card: live badge and minute, both teams, and the latest goal. */
@Composable
fun ScoreCard(modifier: Modifier, match: Match) {
    Column(
        modifier = modifier
            .background(Brand.Night, RoundedCornerShape(20.dp))
            .width(232.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveBadge(finished = match.finished)
            Spacer(Modifier.weight(1f))
            Text(
                text = if (match.finished) "Full time" else "${match.minute}'",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        TeamRow(match.home, match.homeGoals)
        TeamRow(match.away, match.awayGoals)
        Text(
            text = match.lastGoal ?: "Kick-off",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun LiveBadge(finished: Boolean) {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "dot",
    )
    Row(
        modifier = Modifier
            .background(if (finished) Color.White.copy(alpha = 0.15f) else Color(0xFFDC2626), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (!finished) Box(Modifier.size(6.dp).alpha(pulse).background(Color.White, CircleShape))
        Text(if (finished) "FT" else "LIVE", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TeamRow(team: Team, goals: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(Color(team.color), CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(team.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        AnimatedContent(
            targetState = goals,
            transitionSpec = {
                (slideInVertically { -it } + fadeIn()) togetherWith (slideOutVertically { it } + fadeOut())
            },
            label = "goals",
        ) { value ->
            Text("$value", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
    }
}
