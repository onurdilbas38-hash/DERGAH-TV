package de.dergah.tv.ui

import android.view.KeyEvent as AKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dergah.tv.data.Profile
import de.dergah.tv.data.ProfileType
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CancellationException

// ---------------------------------------------------------------- Profile

@Composable
fun ProfilesScreen(state: AppState) {
    @Suppress("UNUSED_VARIABLE") val v = state.store.version
    val profiles = state.store.profiles()
    val first = remember { FocusRequester() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.bgBrush)
            .padding(64.dp),
    ) {
        Logo(40)
        Spacer(Modifier.height(40.dp))
        Text(L.t("choose_profile"), color = Pal.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(28.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            items(profiles, key = { it.id }) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Focusable(
                        onClick = { state.openProfile(p) },
                        modifier = Modifier.size(width = 260.dp, height = 160.dp),
                        shape = RoundedCornerShape(18.dp),
                        scale = 1.07f,
                        focusRequester = if (p == profiles.first()) first else null,
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Pal.Gold.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Person, null, tint = Pal.Gold, modifier = Modifier.size(36.dp))
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(p.name, color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                if (p.type == ProfileType.XTREAM) "Xtream Codes" else "M3U",
                                color = Pal.Sub, fontSize = 14.sp,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(L.t("edit"), { state.push(Screen.EditProfile(p)) }, icon = Icons.Filled.Edit)
                        TvButton(L.t("delete"), { state.store.deleteProfile(p.id) }, icon = Icons.Filled.Delete)
                    }
                }
            }
            item {
                Focusable(
                    onClick = { state.push(Screen.EditProfile(null)) },
                    modifier = Modifier.size(width = 260.dp, height = 160.dp),
                    shape = RoundedCornerShape(18.dp),
                    scale = 1.07f,
                    focusRequester = if (profiles.isEmpty()) first else null,
                    bg = Pal.Surface.copy(alpha = 0.6f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Add, null, tint = Pal.Gold, modifier = Modifier.size(48.dp))
                        Text(L.t("add_profile"), color = Pal.Text, fontSize = 18.sp)
                    }
                }
            }
        }
    }
    RequestInitialFocus(first)
}

@Composable
fun EditProfileScreen(state: AppState, existing: Profile?) {
    var type by rememberSaveable { mutableStateOf(existing?.type?.name ?: ProfileType.XTREAM.name) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var server by rememberSaveable { mutableStateOf(existing?.server ?: "") }
    var user by rememberSaveable { mutableStateOf(existing?.username ?: "") }
    var pass by rememberSaveable { mutableStateOf(existing?.password ?: "") }
    var m3u by rememberSaveable { mutableStateOf(existing?.m3uUrl ?: "") }
    var epg by rememberSaveable { mutableStateOf(existing?.epgUrl ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    val isX = type == ProfileType.XTREAM.name

    fun save() {
        if (isX && (server.isBlank() || user.isBlank() || pass.isBlank())) {
            error = L.t("err_fields"); return
        }
        if (!isX && m3u.isBlank()) {
            error = L.t("err_fields"); return
        }
        val p = Profile(
            id = existing?.id ?: state.store.newId(),
            name = name.ifBlank { if (isX) server.substringAfter("://").substringBefore(':').substringBefore('/') else "M3U" },
            type = if (isX) ProfileType.XTREAM else ProfileType.M3U,
            server = server.trim(), username = user.trim(), password = pass.trim(),
            m3uUrl = m3u.trim(), epgUrl = epg.trim(),
        )
        state.store.saveProfile(p)
        state.openProfile(p)
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(Pal.bgBrush)
            .padding(56.dp)
    ) {
        Column(Modifier.width(360.dp)) {
            Logo(36)
            Spacer(Modifier.height(24.dp))
            Text(
                if (existing == null) L.t("add_profile") else L.t("edit_profile"),
                color = Pal.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Text(L.t("profile_hint"), color = Pal.Sub, fontSize = 15.sp)
        }
        Spacer(Modifier.width(48.dp))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Xtream Codes", { type = ProfileType.XTREAM.name }, selected = isX, focusRequester = first)
                TvButton("M3U Playlist", { type = ProfileType.M3U.name }, selected = !isX)
            }
            TvTextField(name, { name = it }, L.t("profile_name"), Modifier.width(560.dp))
            if (isX) {
                TvTextField(server, { server = it }, L.t("server_url"), Modifier.width(560.dp))
                TvTextField(user, { user = it }, L.t("username"), Modifier.width(560.dp))
                TvTextField(pass, { pass = it }, L.t("password"), Modifier.width(560.dp), password = true)
            } else {
                TvTextField(m3u, { m3u = it }, L.t("m3u_url"), Modifier.width(560.dp))
                TvTextField(epg, { epg = it }, L.t("epg_url"), Modifier.width(560.dp))
            }
            error?.let { Text(it, color = Pal.Red, fontSize = 15.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(L.t("save_login"), { save() }, primary = true)
                if (state.stack.size > 1) TvButton(L.t("cancel"), { state.pop() })
            }
            Spacer(Modifier.height(40.dp))
        }
    }
    RequestInitialFocus(first)
}

// ---------------------------------------------------------------- Laden

@Composable
fun LoadingScreen(state: AppState) {
    val repo = state.repo
    var msg by remember { mutableStateOf(L.t("loading")) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val retry = remember { FocusRequester() }

    LaunchedEffect(attempt) {
        if (repo == null) {
            state.replaceAll(Screen.Profiles); return@LaunchedEffect
        }
        error = null
        try {
            val useCache = !state.loadFresh && repo.hasCache()
            val age = repo.cacheAgeMs()
            try {
                repo.load({ msg = it }, useCache = useCache)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Zwischenspeicher defekt → frisch laden
                if (useCache) repo.load({ msg = it }, useCache = false) else throw e
            }
            state.loadFresh = false
            repo.startBackground(state.scope)
            state.replaceAll(Screen.Home)
            state.afterLoad()
            if (useCache && age > 6 * 3600_000L) state.refreshInBackground()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.toString()
        }
    }
    LaunchedEffect(error) {
        if (error != null) runCatching { retry.requestFocus() }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.bgBrush),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Logo(56)
        Spacer(Modifier.height(10.dp))
        Text(repo?.profile?.name ?: "", color = Pal.Sub, fontSize = 18.sp)
        Spacer(Modifier.height(40.dp))
        val err = error
        if (err == null) {
            CircularProgressIndicator(color = Pal.Gold)
            Spacer(Modifier.height(20.dp))
            Text(msg, color = Pal.Text, fontSize = 18.sp)
        } else {
            Text(L.t("err_load"), color = Pal.Red, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(err, color = Pal.Sub, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.width(700.dp))
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TvButton(L.t("retry"), { attempt++ }, icon = Icons.Filled.Refresh, primary = true, focusRequester = retry)
                TvButton(L.t("profiles"), { state.replaceAll(Screen.Profiles) }, icon = Icons.Filled.Person)
                repo?.profile?.let { p -> TvButton(L.t("edit"), { state.push(Screen.EditProfile(p)) }, icon = Icons.Filled.Edit) }
            }
        }
    }
}

// ---------------------------------------------------------------- PIN

@Composable
fun PinDialog(state: AppState, req: PinRequest) {
    var entered by remember(req) { mutableStateOf("") }
    var wrong by remember(req) { mutableStateOf(false) }
    val first = remember { FocusRequester() }

    fun press(d: Char) {
        if (entered.length >= 4) return
        entered += d
        wrong = false
        if (entered.length == 4) {
            if (req.setMode) {
                state.store.pin = entered
                state.pinRequest = null
                req.onSuccess()
            } else if (entered == state.store.pin) {
                state.pinRequest = null
                req.onSuccess()
            } else {
                wrong = true
                entered = ""
            }
        }
    }

    Dialog(
        onDismissRequest = { state.pinRequest = null },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Pal.Surface)
                .padding(28.dp)
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    if (e.type == KeyEventType.KeyDown && code >= AKeyEvent.KEYCODE_0 && code <= AKeyEvent.KEYCODE_9) {
                        press('0' + (code - AKeyEvent.KEYCODE_0)); true
                    } else {
                        false
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (req.setMode) L.t("pin_new") else L.t("pin_enter"),
                color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (i in 0 until 4) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (i < entered.length) Pal.Gold else Color.White.copy(alpha = 0.15f))
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                if (wrong) L.t("pin_wrong") else if (req.setMode) "" else L.t("pin_default"),
                color = if (wrong) Pal.Red else Pal.Sub, fontSize = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
            val rows = listOf("123", "456", "789", "<0x")
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { c ->
                        val label = when (c) {
                            '<' -> "⌫"
                            'x' -> "✕"
                            else -> c.toString()
                        }
                        Focusable(
                            onClick = {
                                when (c) {
                                    '<' -> entered = entered.dropLast(1)
                                    'x' -> state.pinRequest = null
                                    else -> press(c)
                                }
                            },
                            modifier = Modifier.size(width = 96.dp, height = 60.dp),
                            focusRequester = if (c == '1') first else null,
                            bg = Pal.Surface2,
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = Pal.Text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
        RequestInitialFocus(first)
    }
}
