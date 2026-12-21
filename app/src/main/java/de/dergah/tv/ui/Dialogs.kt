package de.dergah.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.dergah.tv.data.Channel
import de.dergah.tv.i18n.L

/** Einfacher Dialog mit einem Textfeld. */
@Composable
fun TextInputDialog(title: String, label: String, initial: String = "", onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(620.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Pal.Surface)
                .padding(26.dp)
        ) {
            Text(title, color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            TvTextField(text, { text = it }, label, Modifier.fillMaxWidth(), focusRequester = fr)
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(L.t("ok"), { if (text.isNotBlank()) onConfirm(text.trim()) }, primary = true)
                TvButton(L.t("cancel"), onDismiss)
            }
            RequestInitialFocus(fr)
        }
    }
}

/** Kanal zu eigenen Listen hinzufügen / entfernen. */
@Composable
fun AddToListDialog(state: AppState, ch: Channel, onDismiss: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val v = state.store.version
    val lists = state.store.lists(state.pid)
    var newList by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    if (newList) {
        TextInputDialog(L.t("new_list"), L.t("list_name"), onDismiss = { newList = false }) { name ->
            val l = state.store.createList(state.pid, name)
            state.store.toggleInList(state.pid, l.id, ch.id)
            newList = false
            state.showToast(L.f("added_to_list", ch.name, name))
        }
        return
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Pal.Surface)
                .padding(26.dp)
        ) {
            Text(L.t("my_lists"), color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(ch.name, color = Pal.Sub, fontSize = 15.sp)
            Spacer(Modifier.height(14.dp))
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                items(lists, key = { it.id }) { l ->
                    val inList = ch.id in l.ids
                    Focusable(
                        onClick = { state.store.toggleInList(state.pid, l.id, ch.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(vertical = 3.dp),
                        scale = 1.02f,
                        focusRequester = if (l == lists.first()) fr else null,
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(l.name, color = Pal.Text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                            Text("${l.ids.size}", color = Pal.Sub, fontSize = 14.sp)
                            Spacer(Modifier.width(12.dp))
                            Icon(Icons.Filled.Check, null, tint = if (inList) Pal.Gold else Color.White.copy(alpha = 0.1f), modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton(L.t("new_list"), { newList = true }, icon = Icons.Filled.Add, focusRequester = if (lists.isEmpty()) fr else null)
                TvButton(L.t("close"), onDismiss)
            }
            RequestInitialFocus(fr)
        }
    }
}
