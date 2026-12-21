package de.dergah.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dergah.tv.data.Channel
import de.dergah.tv.i18n.L
import de.dergah.tv.ui.AppState
import de.dergah.tv.ui.ChannelLogo
import de.dergah.tv.ui.Focusable
import de.dergah.tv.ui.Pal
import de.dergah.tv.ui.RequestInitialFocus
import de.dergah.tv.ui.Screen
import de.dergah.tv.ui.TvButton

@Composable
fun MultiviewScreen(state: AppState, channels: List<Channel>, first: Channel) {
    val repo = state.repo ?: return
    val slots = remember { mutableStateListOf<Channel?>(first, null, null, null) }
    var audioSlot by remember { mutableIntStateOf(0) }
    var pickFor by remember { mutableStateOf<Int?>(null) }
    var optionsFor by remember { mutableStateOf<Int?>(null) }
    val firstFr = remember { FocusRequester() }
    val maxConn = repo.account?.maxConnections?.toIntOrNull()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (col in 0 until 2) {
                        val i = row * 2 + col
                        val c = slots[i]
                        Focusable(
                            onClick = { if (c == null) pickFor = i else optionsFor = i },
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            shape = RoundedCornerShape(10.dp),
                            scale = 1.0f,
                            focusRequester = if (i == 0) firstFr else null,
                            onFocus = { if (slots[i] != null) audioSlot = i },
                            bg = Pal.Surface,
                            focusedBg = Pal.Surface,
                            contentAlignment = Alignment.Center,
                        ) { f ->
                            if (c != null) {
                                PreviewPlayer(repo.liveUrl(c), Modifier.fillMaxSize(), volume = if (audioSlot == i) 1f else 0f)
                                Row(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ChannelLogo(c.logo, c.name, 32.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(c.name, color = Pal.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    if (audioSlot == i) Icon(de.dergah.tv.ui.DIcons.Audio, null, tint = Pal.Gold, modifier = Modifier.size(20.dp))
                                }
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.Add, null, tint = if (f) Pal.Gold else Pal.Sub, modifier = Modifier.size(48.dp))
                                    Text(L.t("add_channel"), color = if (f) Pal.Text else Pal.Sub, fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (maxConn != null && maxConn < 2) {
            Text(
                L.f("multiview_conn", maxConn),
                color = Pal.Gold, fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 16.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
    RequestInitialFocus(firstFr)

    val pf = pickFor
    if (pf != null) {
        ChannelPickerDialog(channels, onDismiss = { pickFor = null }) { c ->
            slots[pf] = c
            audioSlot = pf
            pickFor = null
        }
    }
    val of = optionsFor
    if (of != null) {
        val c = slots[of]
        val fr = remember { FocusRequester() }
        Dialog(onDismissRequest = { optionsFor = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                Modifier
                    .width(420.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Pal.Surface)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(c?.name ?: "", color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                TvButton(L.t("fullscreen"), {
                    optionsFor = null
                    if (c != null) {
                        state.pop()
                        state.pop()
                        state.playChannel(channels, c)
                    }
                }, primary = true, focusRequester = fr)
                TvButton(L.t("change_channel"), {
                    optionsFor = null
                    pickFor = of
                })
                TvButton(L.t("remove"), {
                    slots[of] = null
                    optionsFor = null
                })
                TvButton(L.t("close"), { optionsFor = null })
                RequestInitialFocus(fr)
            }
        }
    }
}

@Composable
fun ChannelPickerDialog(channels: List<Channel>, onDismiss: () -> Unit, onPick: (Channel) -> Unit) {
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Pal.Surface)
                .padding(22.dp)
        ) {
            Text(L.t("add_channel"), color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
                    Focusable(
                        onClick = { onPick(c) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        scale = 1.02f,
                        focusRequester = if (i == 0) fr else null,
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.num.toString(), color = Pal.Sub, fontSize = 14.sp, modifier = Modifier.width(46.dp))
                            ChannelLogo(c.logo, c.name, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(c.name, color = Pal.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            RequestInitialFocus(fr)
        }
    }
}

@Suppress("unused")
private fun unusedScreen(): Screen? = null
