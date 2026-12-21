package de.dergah.tv.ui

import android.view.KeyEvent as AKeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import de.dergah.tv.i18n.L
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Fokussierbares Element mit TV-Fokus-Effekt (Skalierung + goldener Rahmen). */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    scale: Float = 1.04f,
    focusRequester: FocusRequester? = null,
    onFocus: (() -> Unit)? = null,
    bg: Color = Pal.Surface,
    focusedBg: Color = Pal.Focus,
    showBorder: Boolean = true,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.(Boolean) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val onFocusState = rememberUpdatedState(onFocus)
    LaunchedEffect(focused) { if (focused) onFocusState.value?.invoke() }
    val s by animateFloatAsState(if (focused) scale else 1f, label = "scale")
    var m = modifier
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer { scaleX = s; scaleY = s }
        .clip(shape)
        .background(if (focused) focusedBg else bg)
    if (showBorder && focused) m = m.border(2.dp, Pal.Gold, shape)
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    m = m.clickable(interactionSource = src, indication = null, onClick = onClick)
    Box(m, contentAlignment = contentAlignment) { content(focused) }
}

/** Liefert einen FocusRequester, der sich einmalig fokussiert, wenn [id] gerade "zurückkehrender Fokus" ist. */
@Composable
fun autoFocus(state: AppState, id: String): FocusRequester {
    val fr = remember { FocusRequester() }
    if (state.pendingFocusId == id) {
        LaunchedEffect(Unit) {
            delay(80)
            runCatching { fr.requestFocus() }
            state.pendingFocusId = null
        }
    }
    return fr
}

@Composable
fun RequestInitialFocus(fr: FocusRequester, enabled: Boolean = true) {
    LaunchedEffect(Unit) {
        if (enabled) {
            delay(60)
            runCatching { fr.requestFocus() }
        }
    }
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    Focusable(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(24.dp),
        scale = 1.06f,
        focusRequester = focusRequester,
        bg = when {
            primary -> Pal.Gold
            selected -> Pal.Emerald.copy(alpha = 0.35f)
            else -> Pal.Surface2
        },
        focusedBg = Color.White,
        showBorder = false,
        contentAlignment = Alignment.Center,
    ) { f ->
        val fg = if (primary || f) Color.Black else Pal.Text
        Row(Modifier.padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = fg, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
        }
    }
}

@Composable
fun InfoBadge(text: String, color: Color = Pal.Surface2, textColor: Color = Pal.Text) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Pal.Gold, height: Dp = 4.dp) {
    Box(
        modifier
            .height(height)
            .clip(RoundedCornerShape(height))
            .background(Color.White.copy(alpha = 0.18f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(color)
        )
    }
}

@Composable
fun ChannelLogo(url: String, name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.06f)),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isBlank()) {
            Text(
                name.trim().take(2).uppercase(),
                color = Pal.Gold,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value / 3).sp,
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size / 10),
            )
        }
    }
}

@Composable
fun PosterCard(
    title: String,
    image: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 150.dp,
    progress: Float? = null,
    subtitle: String? = null,
    focusRequester: FocusRequester? = null,
    onFocus: (() -> Unit)? = null,
) {
    Column(modifier.width(width)) {
        Focusable(
            onClick = onClick,
            modifier = Modifier
                .width(width)
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(10.dp),
            scale = 1.08f,
            focusRequester = focusRequester,
            onFocus = onFocus,
            bg = Pal.Surface2,
            focusedBg = Pal.Surface2,
            contentAlignment = Alignment.Center,
        ) {
            Text(
                title.take(24),
                color = Pal.Sub,
                fontSize = 14.sp,
                modifier = Modifier.padding(8.dp),
                maxLines = 3,
            )
            if (image.isNotBlank()) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (progress != null && progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                        .padding(8.dp)
                ) {
                    ProgressBar(progress, Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Pal.Text, fontSize = 13.sp)
        if (subtitle != null) {
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Pal.Sub, fontSize = 12.sp)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Pal.Gold)
    }
}

@Composable
fun Logo(size: Int = 28) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("DERGAH", color = Pal.Gold, fontSize = size.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
        Spacer(Modifier.width(6.dp))
        Text("TV", color = Pal.Text, fontSize = size.sp, fontWeight = FontWeight.Light, letterSpacing = 2.sp)
    }
}

@Composable
fun TvTextField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    val fm = LocalFocusManager.current
    var m = modifier.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown) {
            when (e.nativeKeyEvent.keyCode) {
                AKeyEvent.KEYCODE_DPAD_DOWN -> fm.moveFocus(FocusDirection.Down)
                AKeyEvent.KEYCODE_DPAD_UP -> fm.moveFocus(FocusDirection.Up)
                else -> false
            }
        } else {
            false
        }
    }
    if (focusRequester != null) m = m.focusRequester(focusRequester)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            imeAction = ImeAction.Next,
            keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri,
        ),
        keyboardActions = KeyboardActions(onNext = { fm.moveFocus(FocusDirection.Down) }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Pal.Gold,
            unfocusedBorderColor = Pal.Surface2,
            focusedTextColor = Pal.Text,
            unfocusedTextColor = Pal.Text,
            focusedLabelColor = Pal.Gold,
            unfocusedLabelColor = Pal.Sub,
            cursorColor = Pal.Gold,
            focusedContainerColor = Pal.Surface,
            unfocusedContainerColor = Pal.Surface,
        ),
        modifier = m,
    )
}

@Composable
fun rememberNow(periodMs: Long = 15_000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            delay(periodMs)
            now = System.currentTimeMillis()
        }
    }
    return now
}

fun fmtTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(ms))

fun fmtDate(ms: Long): String =
    SimpleDateFormat("EEEE, dd.MM.", if (L.lang == "tr") Locale("tr") else Locale.GERMANY).format(Date(ms))

fun fmtDateShort(ms: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(ms))

fun fmtDur(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
}
