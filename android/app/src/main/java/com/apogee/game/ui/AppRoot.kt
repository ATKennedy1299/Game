package com.apogee.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apogee.game.game.GameViewModel
import com.apogee.game.game.Screen

@Composable
fun AppRoot(vm: GameViewModel) {
    val fc = vm.flight
    if (vm.screen == Screen.FLIGHT && fc != null) {
        FlightScreen(vm, fc)
        return
    }
    BackHandler(enabled = vm.screen != Screen.HANGAR) { vm.show(Screen.HANGAR) }
    Column(Modifier.fillMaxSize().background(Pal.bg).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        TopBar(vm)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (vm.screen) {
                Screen.RND -> RndScreen(vm)
                Screen.RECORDS -> RecordsScreen(vm)
                else -> HangarScreen(vm)
            }
            if (!vm.save.seenTutorial) Tutorial(vm)
        }
    }
}

@Composable
private fun TopBar(vm: GameViewModel) {
    Row(
        Modifier.fillMaxWidth().background(Pal.top).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo(Modifier.size(26.dp))
        Spacer(Modifier.width(6.dp))
        Text("Apogee", style = Type.title.copy(fontSize = 26.sp))
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for ((s, label) in listOf(Screen.HANGAR to "Hangar", Screen.RND to "R&D", Screen.RECORDS to "Records")) {
                val on = vm.screen == s
                Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Pal.panel2 else Color.Transparent)
                        .clickable(role = Role.Tab) { vm.show(s) }.semantics { selected = on }.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(label, style = Type.button.copy(color = if (on) Pal.ink else Pal.dim)) }
            }
        }
        Text(money(vm.save.cash), style = Type.title.copy(color = Pal.gold, fontSize = 24.sp))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Pal.line))
}

@Composable
fun Logo(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun p(x: Float, y: Float) = Offset(x / 24f * w, y / 24f * h)
        drawPath(Path().apply { moveTo(p(12f, 2f).x, p(12f, 2f).y); cubicTo(p(15f, 4.5f).x, p(15f, 4.5f).y, p(16.5f, 8f).x, p(16.5f, 8f).y, p(16.5f, 12f).x, p(16.5f, 12f).y)
            lineTo(p(16.5f, 17f).x, p(16.5f, 17f).y); lineTo(p(7.5f, 17f).x, p(7.5f, 17f).y); lineTo(p(7.5f, 12f).x, p(7.5f, 12f).y)
            cubicTo(p(7.5f, 8f).x, p(7.5f, 8f).y, p(9f, 4.5f).x, p(9f, 4.5f).y, p(12f, 2f).x, p(12f, 2f).y); close() }, Pal.ink)
        drawPath(Path().apply { moveTo(p(7.5f, 13f).x, p(7.5f, 13f).y); lineTo(p(4.5f, 17f).x, p(4.5f, 17f).y); lineTo(p(4.5f, 19f).x, p(4.5f, 19f).y); lineTo(p(7.5f, 19f).x, p(7.5f, 19f).y); close() }, Pal.accent)
        drawPath(Path().apply { moveTo(p(16.5f, 13f).x, p(16.5f, 13f).y); lineTo(p(19.5f, 17f).x, p(19.5f, 17f).y); lineTo(p(19.5f, 19f).x, p(19.5f, 19f).y); lineTo(p(16.5f, 19f).x, p(16.5f, 19f).y); close() }, Pal.accent)
        drawPath(Path().apply { moveTo(p(10f, 19f).x, p(10f, 19f).y); lineTo(p(14f, 19f).x, p(14f, 19f).y); lineTo(p(12f, 23f).x, p(12f, 23f).y); close() }, Pal.gold)
    }
}

@Composable
private fun Tutorial(vm: GameViewModel) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB303080C)).pointerInput(Unit) { detectTapGestures { } }.padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Panel(Modifier.widthIn(max = 460.dp).fillMaxWidth()) {
            Text("Welcome to Apogee", style = Type.hero.copy(fontSize = 34.sp))
            Spacer(Modifier.height(10.dp))
            val steps = listOf(
                "Build" to "Stack engines and fuel tanks into stages. Thrust must beat weight to leave the pad.",
                "Fly" to "Tap Stage to ignite. Steer with ⟲ ⟳. Ease the throttle if the air-pressure bar turns red.",
                "Earn" to "Every flight pays for altitude and speed. Milestones like Space, Orbit and the Moon pay big.",
                "Upgrade" to "Spend cash in R&D on bigger engines, more stages and better parts. Then go further.",
            )
            steps.forEachIndexed { i, (t, d) ->
                Row(Modifier.padding(vertical = 6.dp)) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(Pal.accent), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = Type.button.copy(color = Color.White))
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(t, style = Type.button)
                        Text(d, style = Type.small)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Let's fly", Modifier.fillMaxWidth(), height = 52.dp, style = Type.h3.copy(color = Color.White)) { vm.dismissTutorial() }
        }
    }
}
