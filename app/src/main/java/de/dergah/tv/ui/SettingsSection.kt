package de.dergah.tv.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import de.dergah.tv.data.Repository
import de.dergah.tv.player.aspectLabelKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dergah.tv.BuildConfigInfo
import de.dergah.tv.data.Kind
import de.dergah.tv.i18n.L

@Composable
private fun SettingBlock(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Pal.Surface.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(22.dp)
    ) {
        Text(title, color = Pal.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
fun SettingsSection(state: AppState) {
    val repo = state.repo ?: return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    var showLocks by rememberSaveable { mutableStateOf(false) }
    var lockKind by rememberSaveable { mutableStateOf(Kind.LIVE) }
    var info by rememberSaveable { mutableStateOf("") }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var hiddenKind by rememberSaveable { mutableStateOf(Kind.LIVE) }
    var sleepPicker by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    fun doImport(text: String) {
        try {
            store.importJson(text)
            state.showToast(L.t("import_done"))
            state.restart()
        } catch (e: Exception) {
            state.showToast(L.t("import_failed") + " " + (e.message ?: ""))
        }
    }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try {
                ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (e: Exception) {
                null
            }
            if (text != null) doImport(text) else state.showToast(L.t("import_failed"))
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 32.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { Text(L.t("nav_settings"), color = Pal.Text, fontSize = 32.sp) }
        if (info.isNotBlank()) item { Text(info, color = Pal.Emerald, fontSize = 16.sp) }

        item {
            SettingBlock(L.t("language")) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Deutsch", { store.lang = "de"; L.lang = "de" }, selected = L.lang == "de")
                    TvButton("Türkçe", { store.lang = "tr"; L.lang = "tr" }, selected = L.lang == "tr")
                }
            }
        }
        item {
            SettingBlock(L.t("playback")) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("autostart_last") + ": " + onOff(store.autostartLast), { store.autostartLast = !store.autostartLast }, selected = store.autostartLast)
                    TvButton(L.t("preview") + ": " + onOff(store.previewEnabled), { store.previewEnabled = !store.previewEnabled }, selected = store.previewEnabled)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("aspect") + ": " + L.t(aspectLabelKey(store.aspect)), { store.aspect = (store.aspect + 1) % 3 })
                    TvButton(L.t("sleep_timer"), { sleepPicker = true })
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("boot_start") + ": " + onOff(store.bootStart), { store.bootStart = !store.bootStart }, selected = store.bootStart)
                    if (store.bootStart && Build.VERSION.SDK_INT >= 23) {
                        TvButton(L.t("grant_overlay"), {
                            try {
                                val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.packageName))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                ctx.startActivity(i)
                            } catch (e: Exception) {
                                state.showToast(L.t("overlay_unavailable"))
                            }
                        })
                    }
                }
                if (store.bootStart) {
                    Spacer(Modifier.height(6.dp))
                    Text(L.t("boot_hint"), color = Pal.Sub, fontSize = 13.sp)
                }
            }
        }
        if (repo.isXtream) item {
            SettingBlock(L.t("live_format")) {
                Text(L.t("live_format_hint"), color = Pal.Sub, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("MPEG-TS (.ts)", { store.liveFormat = "ts" }, selected = store.liveFormat == "ts")
                    TvButton("HLS (.m3u8)", { store.liveFormat = "m3u8" }, selected = store.liveFormat == "m3u8")
                }
            }
        }
        item {
            SettingBlock(L.t("parental")) {
                Text(L.t("parental_hint"), color = Pal.Sub, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("pin_change"), {
                        state.verifyPin { state.pinRequest = PinRequest(true) { info = L.t("pin_saved") } }
                    }, icon = Icons.Filled.Lock)
                    TvButton(
                        if (showLocks) L.t("hide_locks") else L.t("manage_locks"),
                        { if (showLocks) showLocks = false else state.verifyPin { showLocks = true } },
                    )
                }
            }
        }
        if (showLocks) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("nav_live"), { lockKind = Kind.LIVE }, selected = lockKind == Kind.LIVE)
                    TvButton(L.t("nav_movies"), { lockKind = Kind.MOVIE }, selected = lockKind == Kind.MOVIE)
                    if (repo.isXtream) TvButton(L.t("nav_series"), { lockKind = Kind.SERIES }, selected = lockKind == Kind.SERIES)
                }
            }
            items(repo.cats(lockKind), key = { "lock_${it.kind}_${it.id}" }) { c ->
                val locked = store.isLocked(state.pid, c)
                Focusable(
                    onClick = { store.toggleLock(state.pid, c) },
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(50.dp),
                    scale = 1.02f,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Lock, null,
                            tint = if (locked) Pal.Red else Color.White.copy(alpha = 0.15f),
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(c.name, color = Pal.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (locked) L.t("locked") else L.t("unlocked"), color = if (locked) Pal.Red else Pal.Sub, fontSize = 14.sp)
                    }
                }
            }
        }
        item {
            SettingBlock(L.t("hide_categories")) {
                Text(L.t("hide_categories_hint"), color = Pal.Sub, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                TvButton(if (showHidden) L.t("hide_list") else L.t("show_list"), { showHidden = !showHidden })
            }
        }
        if (showHidden) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("nav_live"), { hiddenKind = Kind.LIVE }, selected = hiddenKind == Kind.LIVE)
                    TvButton(L.t("nav_movies"), { hiddenKind = Kind.MOVIE }, selected = hiddenKind == Kind.MOVIE)
                    if (repo.isXtream) TvButton(L.t("nav_series"), { hiddenKind = Kind.SERIES }, selected = hiddenKind == Kind.SERIES)
                }
            }
            items(repo.cats(hiddenKind), key = { "hide_${it.kind}_${it.id}" }) { c ->
                val hidden = store.isHiddenCat(state.pid, c)
                Focusable(
                    onClick = { store.toggleHiddenCat(state.pid, c) },
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(50.dp),
                    scale = 1.02f,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, color = if (hidden) Pal.Sub else Pal.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (hidden) L.t("hidden") else L.t("visible"), color = if (hidden) Pal.Red else Pal.Emerald, fontSize = 14.sp)
                    }
                }
            }
        }
        item {
            SettingBlock(L.t("backup")) {
                Text(L.t("backup_hint"), color = Pal.Sub, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("export"), {
                        val where = exportBackup(ctx, store.exportJson())
                        state.showToast(if (where != null) L.f("export_done", where) else L.t("export_failed"))
                    })
                    TvButton(L.t("import_file"), {
                        try {
                            openDoc.launch(arrayOf("application/json", "text/plain", "*/*"))
                        } catch (e: Exception) {
                            importUrl = true
                        }
                    })
                    TvButton(L.t("import_url"), { importUrl = true })
                }
            }
        }
        item {
            SettingBlock(L.t("profile_section")) {
                Text("${repo.profile.name} · ${if (repo.isXtream) "Xtream Codes" else "M3U"}", color = Pal.Text, fontSize = 17.sp)
                val acc = repo.account
                if (acc != null) {
                    Spacer(Modifier.height(6.dp))
                    val exp = acc.expiry?.let { fmtDateShort(it) } ?: L.t("unlimited")
                    Text("${L.t("status")}: ${acc.status} · ${L.t("valid_until")} $exp · ${L.t("connections")}: ${acc.activeConnections}/${acc.maxConnections}", color = Pal.Sub, fontSize = 14.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton(L.t("switch_profile"), { state.push(Screen.Profiles) }, icon = Icons.Filled.Person)
                    TvButton(L.t("reload"), { state.reload() }, icon = Icons.Filled.Refresh)
                    TvButton(if (state.refreshing) L.t("refreshing") else L.t("refresh_bg"), { state.refreshInBackground() })
                    TvButton(L.t("clear_history"), {
                        store.clearHistory(state.pid); info = L.t("history_cleared")
                    }, icon = Icons.Filled.Delete)
                }
            }
        }
        item {
            SettingBlock(L.t("about")) {
                Text("DERGAH TV ${BuildConfigInfo.version(state.ctx)}", color = Pal.Text, fontSize = 16.sp)
                Text(L.t("about_hint"), color = Pal.Sub, fontSize = 14.sp)
            }
        }
    }
    if (sleepPicker) SleepTimerDialog(state) { sleepPicker = false }
    if (importUrl) {
        TextInputDialog(L.t("import_url"), "https://…", onDismiss = { importUrl = false }) { url ->
            importUrl = false
            state.scope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        Repository.http.newCall(Request.Builder().url(url).header("User-Agent", Repository.UA).build()).execute().use { it.body?.string() ?: "" }
                    }
                    doImport(text)
                } catch (e: Exception) {
                    state.showToast(L.t("import_failed") + " " + (e.message ?: ""))
                }
            }
        }
    }
}

private fun onOff(b: Boolean) = if (b) L.t("on") else L.t("off")

/** Schreibt die Sicherung in den Download-Ordner (oder App-Ordner). Gibt den Ort zurück. */
private fun exportBackup(ctx: Context, json: String): String? {
    val name = "dergah-tv-backup.json"
    return try {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            "Download/$name"
        } else {
            val dir = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            val f = File(dir, name)
            f.writeText(json)
            f.absolutePath
        }
    } catch (e: Exception) {
        null
    }
}
