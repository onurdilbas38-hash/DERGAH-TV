package de.dergah.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import de.dergah.tv.player.LivePlayerScreen
import de.dergah.tv.player.VodPlayerScreen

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

    BackHandler(enabled = state.stack.size > 1) { state.pop() }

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
                }
            }
        }
        val req = state.pinRequest
        if (req != null) PinDialog(state, req)
    }
}
