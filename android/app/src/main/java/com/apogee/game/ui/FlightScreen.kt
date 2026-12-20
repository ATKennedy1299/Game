package com.apogee.game.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.apogee.game.game.Action
import com.apogee.game.game.FlightController
import com.apogee.game.game.GameViewModel
import com.apogee.game.game.HudState
import com.apogee.game.game.Screen
import com.apogee.game.game.Summary
import com.apogee.game.game.ToastKind
import com.apogee.game.render.drawDial
import com.apogee.game.render.fmtDist
import com.apogee.game.render.fmtTime
import com.apogee.game.sim.Hold
import kotlin.math.roundToInt

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
fun FlightScreen(vm: GameViewModel, fc: FlightController) {
    val view = LocalView.current
    DisposableEffect(fc) {
        view.keepScreenOn = true
        val window = view.context.activity()?.window
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = false
            ctl?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(fc) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                fc.tick((now - last) / 1e9)
                last = now
            }
            if (fc.summaryReady && vm.summary == null) vm.finishFlight()
        }
    }
    BackHandler(enabled = vm.summary == null) { fc.act(Action.PAUSE) }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val tm = rememberTextMeasurer()
    val hud = fc.hud

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onKeyEvent { e -> handleKey(fc, e.key, e.type == KeyEventType.KeyDown) },
    ) {
        val compact = maxWidth < 600.dp
        val tall = maxHeight >= 560.dp
        Canvas(
            Modifier.fillMaxSize()
                .onSizeChanged { fc.cam.w = it.width.toFloat(); fc.cam.h = it.height.toFloat() }
                .pointerInput(fc) { detectTransformGestures { _, pan, zoom, _ -> if (zoom != 1f) fc.zoomBy(zoom.toDouble()); fc.pan(pan.x, pan.y) } }
                .pointerInput(fc) { detectTapGestures(onDoubleTap = { fc.zoom = 1.0; fc.mapZoom = 1.0; fc.mapPanX = 0.0; fc.mapPanY = 0.0 }) }
                .semantics { contentDescription = "Flight view" },
        ) {
            fc.frame
            fc.draw(this, tm)
        }

        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(if (compact) 8.dp else 12.dp)) {
            Telemetry(hud, compact, Modifier.align(Alignment.TopStart))
            TopRight(vm, fc, hud, compact, Modifier.align(Alignment.TopEnd))
            if (!compact) {
                ClockBlock(hud, Modifier.align(Alignment.TopCenter), TextAlign.Center)
            }
            val controlsH = if (compact) 102.dp else 56.dp
            if (!compact && tall) StagesPanel(hud, Modifier.align(Alignment.BottomStart).padding(bottom = controlsH + 6.dp))
            Column(Modifier.align(Alignment.BottomEnd).padding(bottom = controlsH + 6.dp), horizontalAlignment = Alignment.End) {
                DialAndThrottle(fc, hud, compact)
            }
            if (compact) ClockBlock(hud, Modifier.align(Alignment.BottomStart).padding(bottom = controlsH + 4.dp), TextAlign.Start)
            Controls(fc, hud, compact, Modifier.align(Alignment.BottomCenter))
            Toasts(fc, Modifier.align(Alignment.TopCenter).padding(top = if (compact) 236.dp else 100.dp, start = 8.dp, end = 8.dp))
        }

        if (hud.paused && vm.summary == null) PauseMenu(vm, fc)
        vm.summary?.let { SummaryOverlay(vm, it) }
    }
}

private fun handleKey(fc: FlightController, key: Key, down: Boolean): Boolean {
    when (key) {
        Key.A, Key.DirectionLeft -> fc.keyLeft = down
        Key.D, Key.DirectionRight -> fc.keyRight = down
        Key.W, Key.DirectionUp, Key.ShiftLeft -> fc.keyThrUp = down
        Key.S, Key.DirectionDown, Key.CtrlLeft -> fc.keyThrDown = down
        else -> {
            if (!down) return false
            val a = when (key) {
                Key.Spacebar -> Action.STAGE
                Key.P -> Action.CHUTE
                Key.Z -> Action.FULL
                Key.X -> Action.CUT
                Key.M -> Action.MAP
                Key.Period -> Action.WARP_UP
                Key.Comma -> Action.WARP_DOWN
                Key.R -> Action.PRO
                Key.F -> Action.RETRO
                Key.T -> Action.FREE
                Key.Escape -> Action.PAUSE
                Key.Equals, Key.NumPadAdd -> { fc.zoomBy(1.25); return true }
                Key.Minus, Key.NumPadSubtract -> { fc.zoomBy(0.8); return true }
                else -> return false
            }
            fc.act(a)
        }
    }
    return true
}

@Composable
private fun HudPanel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Pal.hud).border(1.dp, Pal.hudLine, RoundedCornerShape(12.dp)),
    ) { content() }
}

@Composable
private fun Telemetry(h: HudState, compact: Boolean, modifier: Modifier) {
    val st = if (compact) Type.small.copy(fontSize = 12.sp, lineHeight = 16.sp) else Type.small
    HudPanel(modifier.width(if (compact) 156.dp else 214.dp)) {
        Column(Modifier.padding(horizontal = if (compact) 9.dp else 14.dp, vertical = if (compact) 6.dp else 10.dp)) {
            Text(h.altLabel, style = st)
            Text(h.alt, style = Type.num.copy(fontSize = if (compact) 22.sp else 30.sp, lineHeight = if (compact) 24.sp else 32.sp))
            @Composable fun row(k: String, v: String) {
                Row { Text(k, style = st, modifier = Modifier.weight(1f)); Text(v, style = st.copy(color = Pal.ink, fontWeight = FontWeight.Bold)) }
            }
            row("Speed", h.speed)
            row("Vertical", h.vertical)
            row("Apoapsis", h.apo)
            row("Periapsis", h.peri)
            row("Δv stage/all", h.dv)
            row("TWR", h.twr)
            row("Air (Q)", h.q)
            val qc = when { h.qFrac < 0.6f -> Pal.good; h.qFrac < 0.85f -> Pal.gold; else -> Pal.bad }
            Bar(h.qFrac, qc, Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    }
}

@Composable
private fun HudButton(text: String, modifier: Modifier = Modifier, on: Boolean = false, accent: Boolean = false, minH: Dp = 44.dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.heightIn(min = minH).clip(shape).background(if (accent) Pal.accent else Color(0xC7081016))
            .border(1.dp, if (on) Pal.gold else if (accent) Pal.accent else Color(0x407CC4FF), shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.button.copy(color = if (on) Pal.gold else Color.White), textAlign = TextAlign.Center, maxLines = 1) }
}

@Composable
private fun TopRight(vm: GameViewModel, fc: FlightController, h: HudState, compact: Boolean, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HudPanel {
            Text(money(h.earnings), style = Type.num.copy(color = Pal.gold, fontSize = if (compact) 22.sp else 28.sp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
        @Composable fun buttons() {
            HudButton("Map", on = h.map, minH = if (compact) 40.dp else 44.dp) { fc.act(Action.MAP) }
            HudButton("Pause", minH = if (compact) 40.dp else 44.dp) { fc.act(Action.PAUSE) }
            HudButton("End flight", minH = if (compact) 40.dp else 44.dp) { fc.endManually() }
        }
        if (compact) Column(verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.End) { buttons() }
        else Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { buttons() }
    }
}

@Composable
private fun ClockBlock(h: HudState, modifier: Modifier, align: TextAlign) {
    Column(modifier.widthIn(max = 420.dp), horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start) {
        val shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 8f)
        Text(h.clock, style = Type.num.copy(fontSize = 24.sp, shadow = shadow))
        if (h.warp.isNotEmpty()) Text(h.warp, style = Type.label.copy(color = Pal.gold, shadow = shadow))
        if (h.status.isNotEmpty()) Text(h.status, style = Type.button.copy(fontSize = 16.sp, shadow = shadow), textAlign = align)
    }
}

@Composable
private fun StagesPanel(h: HudState, modifier: Modifier) {
    HudPanel(modifier.width(214.dp)) {
        Column(Modifier.padding(10.dp)) {
            for (r in h.stages) {
                Row {
                    Text(r.label, style = Type.small.copy(fontSize = 13.sp, color = if (r.current) Pal.accent else Pal.ink, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                    Text("${r.engine} · ${(r.pct * 100).roundToInt()}%", style = Type.small.copy(fontSize = 13.sp))
                }
                Bar(r.pct, Pal.sky, Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 5.dp))
            }
            Row {
                Text("Pod", style = Type.small.copy(fontSize = 13.sp, color = Pal.ink, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                Text("Chute: ${h.chute}", style = Type.small.copy(fontSize = 13.sp))
            }
        }
    }
}

@Composable
private fun DialAndThrottle(fc: FlightController, h: HudState, compact: Boolean) {
    val dial = if (compact) 78.dp else 120.dp
    HudPanel {
        Row(Modifier.padding(if (compact) 6.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(dial).semantics { contentDescription = "Attitude indicator" }) { fc.frame; drawDial(fc.f) }
            Column(Modifier.height(dial), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Thr", style = Type.small.copy(fontSize = 11.sp))
                Box(
                    Modifier.weight(1f).width(26.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x1AFFFFFF))
                        .pointerInput(fc) {
                            detectTapGestures { o -> fc.setThrottle(1.0 - o.y / size.height) }
                        }
                        .pointerInput(fc) {
                            detectVerticalDragGestures { change, _ -> fc.setThrottle(1.0 - change.position.y / size.height) }
                        }
                        .semantics { contentDescription = "Throttle ${(h.throttle * 100).roundToInt()} percent"; role = Role.Button },
                    contentAlignment = Alignment.BottomCenter,
                ) { Box(Modifier.fillMaxWidth().fillMaxHeight(h.throttle.coerceIn(0f, 1f)).background(Pal.accent)) }
                Text("${(h.throttle * 100).roundToInt()}%", style = Type.small.copy(fontSize = 12.sp, color = Pal.ink, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
private fun HoldButton(text: String, desc: String, value: Double, fc: FlightController, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier.height(44.dp).clip(shape).background(Color(0xC7081016)).border(1.dp, Color(0x407CC4FF), shape)
            .pointerInput(fc) { detectTapGestures(onPress = { fc.touchInput = value; tryAwaitRelease(); fc.touchInput = 0.0 }) }
            .semantics { contentDescription = desc; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.button.copy(fontSize = 18.sp)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(fc: FlightController, h: HudState, compact: Boolean, modifier: Modifier) {
    if (compact) {
        val cols = if (h.autopilot) 6 else 5
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                HoldButton("⟲", "Rotate left", 1.0, fc, Modifier.weight(1f))
                HoldButton("⟳", "Rotate right", -1.0, fc, Modifier.weight(1f))
                HudButton("−", Modifier.weight(1f)) { fc.act(Action.THR_DOWN) }
                HudButton("+", Modifier.weight(1f)) { fc.act(Action.THR_UP) }
                HudButton("Stage", Modifier.weight(1.5f), accent = true) { fc.act(Action.STAGE) }
                if (cols == 6) HudButton("Pro", Modifier.weight(1f), on = h.hold == Hold.PROGRADE) { fc.act(Action.PRO) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                HudButton("Chute", Modifier.weight(if (cols == 6) 1.6f else 2.4f)) { fc.act(Action.CHUTE) }
                HudButton("«", Modifier.weight(1f)) { fc.act(Action.WARP_DOWN) }
                HudButton("»", Modifier.weight(1f)) { fc.act(Action.WARP_UP) }
                HudButton("Cut", Modifier.weight(1f)) { fc.act(Action.CUT) }
                if (cols == 6) HudButton("Retro", Modifier.weight(1.4f), on = h.hold == Hold.RETROGRADE) { fc.act(Action.RETRO) }
            }
        }
    } else {
        FlowRow(modifier.widthIn(max = 780.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HoldButton("⟲", "Rotate left", 1.0, fc, Modifier.width(52.dp))
            HoldButton("⟳", "Rotate right", -1.0, fc, Modifier.width(52.dp))
            HudButton("−", Modifier.width(48.dp)) { fc.act(Action.THR_DOWN) }
            HudButton("+", Modifier.width(48.dp)) { fc.act(Action.THR_UP) }
            HudButton("Stage", Modifier.width(96.dp), accent = true) { fc.act(Action.STAGE) }
            HudButton("Chute", Modifier.widthIn(min = 76.dp)) { fc.act(Action.CHUTE) }
            if (h.autopilot) {
                HudButton("Pro", Modifier.widthIn(min = 64.dp), on = h.hold == Hold.PROGRADE) { fc.act(Action.PRO) }
                HudButton("Retro", Modifier.widthIn(min = 76.dp), on = h.hold == Hold.RETROGRADE) { fc.act(Action.RETRO) }
            }
            HudButton("«", Modifier.width(48.dp)) { fc.act(Action.WARP_DOWN) }
            HudButton("»", Modifier.width(48.dp)) { fc.act(Action.WARP_UP) }
        }
    }
}

@Composable
private fun Toasts(fc: FlightController, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in fc.toasts) {
            val c = when (t.kind) { ToastKind.MILESTONE -> Pal.gold; ToastKind.BAD -> Pal.bad; ToastKind.NORMAL -> Pal.ink }
            Text(
                t.text, style = Type.button.copy(color = c),
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xD9081016))
                    .border(1.dp, if (t.kind == ToastKind.NORMAL) Pal.line else c, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun Scrim(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB303080C)).pointerInput(Unit) { detectTapGestures { } }.padding(16.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun PauseMenu(vm: GameViewModel, fc: FlightController) {
    Scrim {
        Panel(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Text("Paused", style = Type.hero)
            Text("Time is frozen. Your rocket will wait.", style = Type.small, modifier = Modifier.padding(bottom = 16.dp))
            PrimaryButton("Resume", Modifier.fillMaxWidth(), height = 52.dp, style = Type.h3.copy(color = Color.White)) { fc.act(Action.PAUSE) }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("End & collect", Modifier.weight(1f)) { fc.paused = false; fc.endManually() }
                SecondaryButton(if (vm.save.muted) "Sound off" else "Sound on", Modifier.weight(1f)) { vm.toggleMute() }
            }
            Spacer(Modifier.height(14.dp))
            Text("Steer with the ⟲ ⟳ buttons. Drag the throttle bar or tap − +. Stage ignites, then drops empty stages. Pinch to zoom; Map shows your path.", style = Type.small)
        }
    }
}

@Composable
private fun SummaryOverlay(vm: GameViewModel, s: Summary) {
    Scrim {
        Panel(Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(s.title, style = Type.hero.copy(color = if (s.good) Pal.good else Pal.bad, fontSize = 40.sp))
            Text(s.why, style = Type.small, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                BigStat(fmtDist(s.maxAlt), "Max altitude")
                BigStat("%,d".format(s.maxSpeed.roundToInt()), "Top speed m/s")
                BigStat(fmtTime(s.time).removePrefix("T+ "), "Flight time")
            }
            Spacer(Modifier.height(12.dp))
            @Composable fun line(a: String, b: String, c: Color = Pal.ink) {
                Row(Modifier.padding(vertical = 3.dp)) { Text(a, style = Type.body.copy(color = c), modifier = Modifier.weight(1f)); Text(b, style = Type.body.copy(color = c)) }
            }
            line("Altitude pay", money(s.earnings.alt))
            line("Speed pay", money(s.earnings.speed))
            if (s.earnings.bonus > 0) line("Mission bonuses", money(s.earnings.bonus))
            if (s.earnings.recovered) line("Recovery ×1.25", "+" + money(s.earnings.total - (s.earnings.total / 1.25).roundToInt()))
            for (m in s.milestones) line("★ " + m.name, money(m.reward), Pal.gold)
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Pal.line))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Earned", style = Type.button, modifier = Modifier.weight(1f))
                Text(money(s.total), style = Type.title.copy(color = Pal.gold))
            }
            if (s.affordable > 0) Text("You can afford ${s.affordable} thing${if (s.affordable > 1) "s" else ""} in R&D.", style = Type.small, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Launch again", Modifier.fillMaxWidth(), height = 52.dp, style = Type.h3.copy(color = Color.White)) { vm.relaunch() }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.affordable > 0) SecondaryButton("Go to R&D", Modifier.weight(1f)) { vm.closeFlight(Screen.RND) }
                SecondaryButton("Hangar", Modifier.weight(1f)) { vm.closeFlight(Screen.HANGAR) }
            }
        }
    }
}
