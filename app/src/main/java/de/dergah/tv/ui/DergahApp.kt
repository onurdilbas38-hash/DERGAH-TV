package de.dergah.tv.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dergah.tv.i18n.L
import de.dergah.tv.player.LivePlayerScreen
import de.dergah.tv.player.MultiviewScreen
import de.dergah.tv.player.VodPlayerScreen
import kotlinx.coroutines.delay

/** Die Oberfläche ist für 1280 dp Breite entworfen und wird auf jedes Gerät skaliert. */
@Composable
fun ScaledUi(content: @Composable () -> Unit) {
    val cfg = LocalConfiguration.current
    val d = LocalDensity.current
    val widthDp = cfg.screenWidthDp.coerceAtLeast(320)
    val factor = widthDp / 1280f
    CompositionLocalProvider(LocalDensity provides Density(d.density * factor, d.fontScale), content = content)
}

@Composable
fun DergahApp(state: AppState) {
    val holder = rememberSaveableStateHolder()
    val seen = remember { mutableSetOf<Long>() }
    val ids = state.stack.map { it.id }
    LaunchedEffect(ids) {
        val cur = ids.toSet()
        (seen - cur).forEach { holder.removeState(it) }
        seen.retainAll(cur)
        seen.addAll(cur)
    }
    val top = state.stack.lastOrNull()
    val activity = LocalContext.current as? Activity

    BackHandler(enabled = state.stack.size > 1) { state.pop() }

    // Erinnerungen prüfen
    LaunchedEffect(Unit) {
        while (true) {
            state.store.pruneReminders()
            val now = System.currentTimeMillis()
            val due = state.store.reminders().firstOrNull { it.pid == state.pid && it.start - now in -60_000L..60_000L }
            if (due != null && state.activeReminder == null) {
                state.store.removeReminder(due)
                state.activeReminder = due
            }
            delay(15_000)
        }
    }

    // Sleep-Timer
    LaunchedEffect(Unit) {
        while (true) {
            val at = state.sleepAt
            if (at != null && System.currentTimeMillis() >= at && !state.sleepDialog) state.sleepDialog = true
            delay(5_000)
        }
    }

    // Inhalte täglich aktualisieren
    LaunchedEffect(Unit) {
        while (true) {
            delay(30 * 60_000L)
            val r = state.repo
            if (r != null && r.cacheAgeMs() > 24 * 3600_000L) state.refreshInBackground()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Pal.Bg)
    ) {
        if (top != null) {
            holder.SaveableStateProvider(top.id) {
                when (val s = top.screen) {
                    is Screen.Profiles -> ProfilesScreen(state)
                    is Screen.EditProfile -> EditProfileScreen(state, s.profile)
                    is Screen.Loading -> LoadingScreen(state)
                    is Screen.Home -> HomeScreen(state)
                    is Screen.LivePlayer -> LivePlayerScreen(state, s.channels, s.index)
                    is Screen.MovieDetail -> MovieDetailScreen(state, s.movie)
                    is Screen.SeriesDetail -> SeriesDetailScreen(state, s.series)
                    is Screen.VodPlayer -> VodPlayerScreen(state, s.item)
                    is Screen.Catchup -> CatchupScreen(state, s.channel)
                    is Screen.Multiview -> MultiviewScreen(state, s.channels, s.first)
                }
            }
        }

        // Toast
        var visible by remember { mutableIntStateOf(0) }
        LaunchedEffect(state.toastToken) {
            if (state.toast != null) {
                visible = state.toastToken
                delay(if ((state.toast?.length ?: 0) > 60) 8000 else 3500)
                if (visible == state.toastToken) state.toast = null
            }
        }
        AnimatedVisibility(
            visible = state.toast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 40.dp),
        ) {
            Box(
                Modifier
                    .widthIn(max = 900.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE1A2333))
                    .padding(horizontal = 26.dp, vertical = 14.dp)
            ) {
                Text(state.toast ?: "", color = Pal.Text, fontSize = 17.sp)
            }
        }

        val req = state.pinRequest
        if (req != null) PinDialog(state, req)

        val rem = state.activeReminder
        if (rem != null) {
            val fr = remember { FocusRequester() }
            Dialog(onDismissRequest = { state.activeReminder = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(
                    Modifier
                        .width(560.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Pal.Surface)
                        .padding(28.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Notifications, null, tint = Pal.Gold)
                        Spacer(Modifier.width(10.dp))
                        Text(L.t("reminder"), color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(rem.title, color = Pal.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("${rem.channelName} · ${fmtTime(rem.start)}", color = Pal.Sub, fontSize = 16.sp)
                    Spacer(Modifier.height(22.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(L.t("switch_now"), {
                            state.activeReminder = null
                            state.openReminder(rem)
                        }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = fr)
                        TvButton(L.t("close"), { state.activeReminder = null })
                    }
                    RequestInitialFocus(fr)
                }
            }
        }

        if (state.sleepDialog) {
            var secs by remember { mutableIntStateOf(30) }
            val fr = remember { FocusRequester() }
            LaunchedEffect(Unit) {
                while (secs > 0) {
                    delay(1000)
                    secs--
                }
                state.sleepDialog = false
                state.sleepAt = null
                activity?.finish()
            }
            Dialog(onDismissRequest = { }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(
                    Modifier
                        .width(520.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Pal.Surface)
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(L.t("sleep_timer"), color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text(L.f("sleep_closing", secs), color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(22.dp))
                    TvButton(L.t("keep_watching"), {
                        state.sleepDialog = false
                        state.sleepAt = null
                    }, primary = true, focusRequester = fr)
                    RequestInitialFocus(fr)
                }
            }
        }
    }
}

/** Auswahl für den Sleep-Timer. */
@Composable
fun SleepTimerDialog(state: AppState, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Pal.Surface)
                .padding(26.dp)
        ) {
            Text(L.t("sleep_timer"), color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            val at = state.sleepAt
            if (at != null) {
                val min = ((at - System.currentTimeMillis()) / 60_000).coerceAtLeast(0)
                Text(L.f("sleep_active", min), color = Pal.Gold, fontSize = 15.sp)
            }
            Spacer(Modifier.height(14.dp))
            listOf(15, 30, 60, 90, 120).forEachIndexed { i, m ->
                TvButton(
                    "$m ${L.t("minutes")}",
                    {
                        state.sleepAt = System.currentTimeMillis() + m * 60_000L
                        state.showToast(L.f("sleep_set", m))
                        onDismiss()
                    },
                    modifier = Modifier.padding(vertical = 4.dp),
                    focusRequester = if (i == 0) fr else null,
                )
            }
            TvButton(L.t("off"), {
                state.sleepAt = null
                onDismiss()
            }, modifier = Modifier.padding(vertical = 4.dp))
            RequestInitialFocus(fr)
        }
    }
}
