package com.tonyvid.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tonyvid.app.ui.theme.Palette
import com.tonyvid.app.ui.theme.Radius
import com.tonyvid.app.ui.theme.Space

/** The one filled, amber action on a screen (Export, New project). */
@Composable
fun AccentButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 40.dp),
        shape = RoundedCornerShape(Radius.control),
        colors = ButtonDefaults.buttonColors(
            containerColor = Palette.amber,
            contentColor = Palette.onAmber,
            disabledContainerColor = Palette.surface3,
            disabledContentColor = Palette.muted,
        ),
        contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(Space.s))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Panels stop at a little over half the screen, so the video stays in view while editing. */
@Composable
fun sheetMaxHeight(): Dp = (LocalConfiguration.current.screenHeightDp * 0.55f).dp

data class ToolSpec(val icon: ImageVector, val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

data class ToolGroup(val name: String, val tools: List<ToolSpec>)

/**
 * Tools sorted into named groups. With more than one group, a row of text tabs picks the group,
 * so no tool hides off the edge. A long group still scrolls, with a fade showing there's more.
 */
@Composable
fun ToolGroups(groups: List<ToolGroup>, selected: Int, onSelect: (Int) -> Unit, leading: (@Composable () -> Unit)? = null) {
    val index = selected.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
    Column(Modifier.fillMaxWidth().background(Palette.surface1)) {
        if (groups.size > 1 || leading != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Space.l).padding(top = Space.s),
                horizontalArrangement = Arrangement.spacedBy(Space.xl),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.invoke()
                if (groups.size > 1) groups.forEachIndexed { i, g ->
                    val on = i == index
                    Column(
                        Modifier
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(i) }
                            .padding(vertical = Space.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(g.name, style = MaterialTheme.typography.labelLarge, color = if (on) Palette.ink else Palette.muted)
                        Spacer(Modifier.height(Space.xs))
                        Box(Modifier.height(2.dp).widthIn(min = 16.dp).background(if (on) Palette.ink else Palette.surface1, RoundedCornerShape(1.dp)))
                    }
                }
            }
        }
        val scroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    // Fade the right edge while more tools are off screen.
                    if (scroll.value < scroll.maxValue) {
                        drawRect(Brush.horizontalGradient(listOf(Palette.surface1.copy(alpha = 0f), Palette.surface1), startX = size.width - 48.dp.toPx(), endX = size.width))
                    }
                }
                .horizontalScroll(scroll)
                .padding(horizontal = Space.s, vertical = Space.s),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            groups.getOrNull(index)?.tools?.forEach { Tool(it) }
        }
    }
}

@Composable
private fun Tool(spec: ToolSpec) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "press")
    val color = if (spec.enabled) Palette.ink2 else Palette.muted.copy(alpha = 0.5f)
    Column(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .widthIn(min = 64.dp)
            .heightIn(min = 56.dp)
            .clickable(interactionSource = source, indication = null, enabled = spec.enabled, onClick = spec.onClick)
            .padding(horizontal = Space.s, vertical = Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(spec.icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(Space.xs))
        Text(spec.label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, softWrap = false)
    }
}
