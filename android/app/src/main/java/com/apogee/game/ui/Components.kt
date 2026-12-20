package com.apogee.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun money(n: Long) = "$" + "%,d".format(n)
fun money(n: Int) = money(n.toLong())

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Pal.panel)
            .border(1.dp, Pal.line, RoundedCornerShape(12.dp))
            .padding(12.dp),
        content = content,
    )
}

@Composable
fun Chip(text: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(shape)
            .background(if (selected) Color(0xFF3A2220) else Pal.panel2)
            .border(1.dp, if (selected) Pal.accent else Pal.line, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.label.copy(color = if (enabled) Pal.ink else Pal.dim.copy(alpha = 0.5f)))
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, height: Dp = 60.dp, style: TextStyle = Type.title.copy(color = Color.White), onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.height(height + 5.dp)) {
        Box(Modifier.fillMaxWidth().height(height).offset(y = 5.dp).clip(shape).background(Pal.accentDark))
        Box(
            Modifier.fillMaxWidth().height(height).clip(shape).background(Pal.accent).clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Text(text, style = style, textAlign = TextAlign.Center) }
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, color: Color = Pal.ink, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.defaultMinSize(minHeight = 48.dp).clip(shape).background(Pal.panel2).border(1.dp, Pal.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.button.copy(color = color), textAlign = TextAlign.Center) }
}

@Composable
fun BigStat(value: String, label: String, valueColor: Color = Pal.ink, valueStyle: TextStyle = Type.num) {
    Column {
        Text(value, style = valueStyle.copy(color = valueColor))
        Text(label, style = Type.small)
    }
}

@Composable
fun Pips(level: Int, count: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { k ->
            Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (k <= level) Pal.accent else Pal.panel2))
        }
    }
}

@Composable
fun Tag(text: String) {
    Text(text, style = Type.small.copy(color = Pal.ink), modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Pal.panel2).padding(horizontal = 8.dp, vertical = 2.dp))
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = Color(0x1AFFFFFF), h: Dp = 8.dp) {
    Box(modifier.height(h).clip(RoundedCornerShape(h / 2)).background(track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(h).clip(RoundedCornerShape(h / 2)).background(color))
    }
}

@Composable
fun RowScope.Spacer1() = Box(Modifier.weight(1f))

@Composable
fun Dot(color: Color, size: Dp = 8.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(size / 2)).background(color))
