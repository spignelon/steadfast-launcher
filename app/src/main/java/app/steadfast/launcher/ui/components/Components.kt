package app.steadfast.launcher.ui.components

import app.steadfast.launcher.ui.theme.pageBackground
import app.steadfast.launcher.ui.theme.panelFrame
import app.steadfast.launcher.ui.theme.buttonFrame
import app.steadfast.launcher.ui.theme.buttonTextColor
import app.steadfast.launcher.data.themes.TitleRule
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.draw.alpha
import app.steadfast.launcher.ui.theme.LocalLook
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.steadfast.launcher.ui.theme.LocalPalette
import app.steadfast.launcher.ui.theme.Palette
import app.steadfast.launcher.ui.theme.SIcon
import app.steadfast.launcher.ui.theme.SIcons

/**
 * Makes everything inside this area a touch target, so a tap on empty space of a page drawn over another screen (an empty
 * filter result, the gap under a list) stops here instead of falling through to the row underneath and opening an app.
 * The events themselves are left unconsumed: consuming them would stop buttons on the page from seeing their own taps.
 */
fun Modifier.blockTouchesBelow(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(PointerEventPass.Final)
    }
}

/** A fully opaque surface colour for sheets/dialogs (glass palettes are translucent). */
val Palette.solid: Color get() = if (glass) Color(0xFF1A1A22) else surface

/** Tap feedback: soft spring scale + optional haptic on long press. No ripple, calmer look. */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    haptics: Boolean = true,
    pressedScale: Float = 0.96f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    val haptic = LocalHapticFeedback.current
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (pressed) 0.8f else 1f
        }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
            onLongClick = onLongClick?.let { lc ->
                {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    lc()
                }
            },
        )
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
    small: Boolean = false,
) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val bg = if (filled) p.accent else p.text.copy(alpha = 0.08f)
    val fg = buttonTextColor(if (filled) p.onAccent else p.text)
    Box(
        modifier
            .then(if (!enabled && look.button.style != app.steadfast.launcher.data.themes.FrameStyle.NONE) Modifier.alpha(0.55f) else Modifier)
            .buttonFrame(look.pill, if (enabled) bg else bg.copy(alpha = bg.alpha * 0.35f), active = filled)
            .pressable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (small) 18.dp else 26.dp, vertical = if (small) 10.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (look.buttonCaps) text.uppercase() else text, color = fg, fontSize = if (small) 14.sp else 16.sp,
            fontWeight = if (look.custom) FontWeight(look.buttonWeight.coerceIn(100, 900)) else FontWeight.Medium,
            letterSpacing = look.buttonSpacing.sp, fontFamily = look.displayFont, maxLines = 1,
            style = labelStyle(),
        )
    }
}

/** The text style for labels on buttons: the normal one, plus the game-GUI drop shadow when the theme asks for it. */
@Composable
fun labelStyle(): androidx.compose.ui.text.TextStyle {
    val look = LocalLook.current
    val base = LocalTextStyle.current
    return if (look.button.textShadow) base.copy(shadow = Shadow(Color(0xFF3F3F3F), Offset(3f, 3f), 0f)) else base
}

@Composable
fun CircleIconButton(
    path: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 52.dp,
    description: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    Box(
        modifier
            .size(size)
            .buttonFrame(LocalLook.current.round, if (active) p.accent else p.text.copy(alpha = if (p.dark) 0.10f else 0.07f), active = active)
            .pressable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        SIcon(path, tint = buttonTextColor(if (active) p.onAccent else p.text), size = size * 0.46f, description = description ?: defaultIconLabel(path))
    }
}

private fun defaultIconLabel(path: String): String? = when (path) {
    SIcons.Phone -> "Phone"
    SIcons.Camera -> "Camera"
    SIcons.Search -> "Search"
    SIcons.Moon -> "Focus mode"
    SIcons.Plus -> "Increase"
    "M5 12h14" -> "Decrease"
    SIcons.Reset -> "Reset"
    SIcons.Flag -> "Lap"
    SIcons.Skip -> "Skip"
    SIcons.Play -> "Start"
    SIcons.Pause -> "Pause"
    else -> null
}

/** Full-screen dim + bottom sheet. Back dismisses. */
@Composable
fun SheetHost(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .panelFrame(LocalLook.current.sheet, p.solid, opaque = true)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp).height(4.dp)
                        .clip(LocalLook.current.bar(2.dp))
                        .background(p.text.copy(alpha = 0.2f)),
                )
                Spacer(Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
fun SheetAction(title: String, icon: String? = null, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(LocalLook.current.shape(14.dp)).pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            SIcon(icon, tint = if (danger) LocalLook.current.danger else p.text, size = 22.dp)
            Spacer(Modifier.width(16.dp))
        }
        val look = LocalLook.current
        Text(
            if (look.buttonCaps) title.uppercase() else title, color = if (danger) look.danger else p.text, fontSize = 17.sp,
            letterSpacing = look.buttonSpacing.sp, fontFamily = look.displayFont,
            fontWeight = if (look.custom) FontWeight(look.buttonWeight.coerceIn(100, 900)) else null,
        )
    }
}

// ---------------- Settings building blocks ----------------

/** Scrollable settings-style page with a large title and back arrow. */
@Composable
fun PageScaffold(title: String, onBack: () -> Unit, scroll: Boolean = true, actions: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .pageBackground(p)
            .statusBarsPadding(),
    ) {
        val look = LocalLook.current
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp)
                    .buttonFrame(look.round, Color.Transparent)
                    .pressable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                SIcon(SIcons.Back, tint = buttonTextColor(p.text), size = 26.dp, description = "Back")
            }
            Spacer(Modifier.weight(1f))
            if (look.custom && look.spec?.logo?.showInSettings == true) {
                ThemeLogoImage(look.spec.logo.size.coerceAtMost(110f), 0.9f, Modifier.padding(end = 8.dp))
            }
            actions()
        }
        if (look.custom) {
            EffectText(
                if (look.titleCaps) title.uppercase() else title, look.titleColor ?: p.text, look.titleSize.sp,
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp), fontWeight = FontWeight(look.titleWeight.coerceIn(100, 900)),
                letterSpacing = look.titleSpacing.sp, fontFamily = look.displayFont,
            )
            val rule = look.labelColor ?: p.accent
            when (look.titleRule) {
                TitleRule.NONE -> {}
                TitleRule.LINE -> Box(Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp).fillMaxWidth().height(1.dp).background(rule.copy(alpha = 0.5f)))
                TitleRule.BAR, TitleRule.NOTCH -> Row(Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(56.dp).height(3.dp).background(rule))
                    Box(Modifier.padding(start = 4.dp).weight(1f).height(1.dp).background(rule.copy(alpha = 0.3f)))
                }
            }
        } else Text(
            title, color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Light,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        if (scroll) {
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding(),
                content = {
                    content()
                    Spacer(Modifier.height(48.dp))
                },
            )
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(), content = content)
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    val p = LocalPalette.current
    val look = LocalLook.current
    val shown = if (!look.custom || look.labelCaps) text.uppercase() else text
    Text(
        look.labelPrefix + shown + look.labelSuffix,
        color = look.labelColor ?: p.accent, fontSize = if (look.custom) 13.sp else 12.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 1.6.sp, fontFamily = look.displayFont,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 8.dp),
    )
}

@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.pressable(pressedScale = 0.99f, onClick = onClick) else it }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 17.sp)
            if (subtitle != null) Text(subtitle, color = p.textDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    SettingRow(title, subtitle, onClick = { onChange(!checked) }) {
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onAccent, checkedTrackColor = p.accent,
                uncheckedThumbColor = p.textDim, uncheckedTrackColor = p.text.copy(alpha = 0.08f), uncheckedBorderColor = p.line,
            ),
        )
    }
}

@Composable
fun ValueText(text: String) {
    Text(text, color = LocalPalette.current.textDim, fontSize = 15.sp)
}

@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, horizontalPadding: androidx.compose.ui.unit.Dp = 24.dp) {
    val p = LocalPalette.current
    androidx.compose.foundation.layout.FlowRow(
        modifier.padding(horizontal = horizontalPadding, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            val look = LocalLook.current
            Box(
                Modifier
                    .buttonFrame(look.pill, if (on) p.accent else p.text.copy(alpha = 0.08f), active = on)
                    .pressable(pressedScale = 0.94f) { onSelect(value) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    if (look.buttonCaps && label.length > 2) label.uppercase() else label,
                    color = buttonTextColor(if (on) p.onAccent else p.text), fontSize = 14.sp,
                    letterSpacing = look.buttonSpacing.sp, fontFamily = look.displayFont, style = labelStyle(),
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, valueLabel: String, steps: Int = 0, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = p.text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            ValueText(valueLabel)
        }
        Slider(
            value = value, onValueChange = onChange, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.text.copy(alpha = 0.12f)),
        )
    }
}

@Composable
fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 24.dp).background(LocalPalette.current.line))
}

fun contentPadding(h: Int = 24, v: Int = 0) = PaddingValues(horizontal = h.dp, vertical = v.dp)
