package com.apogee.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apogee.game.game.GameViewModel
import com.apogee.game.render.Art
import com.apogee.game.render.LayoutStage
import com.apogee.game.render.TopSpec
import com.apogee.game.render.drawRocket
import com.apogee.game.render.layoutRocket
import com.apogee.game.sim.Category
import com.apogee.game.sim.Design
import com.apogee.game.sim.Parts
import com.apogee.game.sim.designStats
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun HangarScreen(vm: GameViewModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 720.dp
        val previewH = max(300.dp.value, maxHeight.value * 0.44f).dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                RocketPreview(vm, Modifier.weight(1f).fillMaxHeight())
                Box(Modifier.width(1.dp).fillMaxHeight().background(Pal.line))
                Column(Modifier.widthIn(max = 600.dp).weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp)) { Editor(vm) }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                RocketPreview(vm, Modifier.fillMaxWidth().height(previewH))
                Column(Modifier.padding(16.dp)) { Editor(vm) }
            }
        }
    }
}

@Composable
private fun RocketPreview(vm: GameViewModel, modifier: Modifier) {
    val design = vm.save.design
    val tm = rememberTextMeasurer()
    val labelStyle = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.White)
    Box(modifier.semantics { contentDescription = "Rocket preview on the launch pad" }) {
        Canvas(Modifier.fillMaxSize()) { drawPreview(design, tm, labelStyle) }
        Column(Modifier.padding(16.dp)) {
            Text(vm.bestText(), style = Type.hero)
            val g = vm.nextGoal()
            Spacer(Modifier.height(6.dp))
            Text(
                if (g != null) "Next goal: ${g.name}: ${g.desc} (+${money(g.reward)})" else "Every milestone done. Legend.",
                style = Type.label.copy(color = Color(0xFF0B2235)),
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xB3FFFFFF)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

private fun DrawScope.drawPreview(design: Design, tm: androidx.compose.ui.text.TextMeasurer, labelStyle: TextStyle) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2F7FD4), Color(0xFFCBE9FF))))
    val l = layoutRocket(design.stages.mapIndexed { i, s -> LayoutStage(s.engine, s.tanks, if (i == 0) design.fins else "none") }, TopSpec(design.nose, design.chute))
    val groundY = h * 0.86f
    val sc = min(min((groundY - h * 0.24f) / max(l.h, 10f), w * 0.24f / l.w), 22f * density)
    drawPath(Path().apply {
        moveTo(0f, groundY); quadraticBezierTo(w * 0.2f, groundY - h * 0.12f, w * 0.45f, groundY)
        quadraticBezierTo(w * 0.75f, groundY - h * 0.18f, w, groundY - h * 0.04f); lineTo(w, h); lineTo(0f, h); close()
    }, Color(0xFF6AA86A))
    drawRect(Art.grass, Offset(0f, groundY), Size(w, h - groundY))
    drawRect(Color(0xFF8F969B), Offset(w / 2 - 14 * sc, groundY - 1.2f * sc), Size(28 * sc, 1.2f * sc + 2))
    val tx = w / 2 - (l.w / 2 + 5) * sc
    val th = max(l.h + 4, 20f) * sc
    val sw = max(2f, sc * 0.4f)
    drawLine(Art.tower, Offset(tx, groundY), Offset(tx, groundY - th), sw)
    drawLine(Art.tower, Offset(tx - 3 * sc, groundY), Offset(tx - 3 * sc, groundY - th), sw)
    var y = 0f
    while (y < th - 3 * sc) { drawLine(Art.tower, Offset(tx, groundY - y), Offset(tx - 3 * sc, groundY - y - 3 * sc), sw); y += 3 * sc }
    val base = groundY - 1.2f * sc
    withTransform({ translate(w / 2, base); scale(sc, -sc, Offset.Zero) }) { drawRocket(l) }
    design.stages.indices.forEach { i ->
        val parts = l.parts.filter { it.stage == i }
        if (parts.isEmpty()) return@forEach
        val y0 = parts.minOf { it.y }; val y1 = parts.maxOf { it.y + it.h }
        val ym = base - (y0 + y1) / 2 * sc
        val x = w / 2 + (l.w / 2 + 2.5f) * sc + 8 * density
        val res = tm.measure("Stage ${i + 1}", labelStyle)
        drawRect(Color(0xCC0B1820), Offset(x - 4 * density, ym - res.size.height / 2 - 3 * density), Size(res.size.width + 10 * density, res.size.height + 6 * density))
        drawText(res, topLeft = Offset(x + density, ym - res.size.height / 2))
        drawLine(Color(0x800B1820), Offset(x - 4 * density, base - y0 * sc), Offset(x - 4 * density, base - y1 * sc), density)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Editor(vm: GameViewModel) {
    val save = vm.save
    val d = save.design
    val st = designStats(d, save)
    val slots = save.tankSlots
    val maxStages = save.maxStages
    val tooHeavy = st.stages[0].twr < 1

    LaunchedEffect(vm.launchBlocked) { if (vm.launchBlocked) { delay(1600); vm.launchBlocked = false } }

    Text("Build your rocket", style = Type.title)
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BigStat("%.2f t".format(st.mass), "Mass")
        BigStat("%,d m/s".format(st.dvVac.roundToInt()), "Total Δv (vacuum)")
        BigStat("%.2f".format(st.stages[0].twr), "Liftoff TWR", if (tooHeavy) Pal.bad else Pal.ink)
    }
    Spacer(Modifier.height(12.dp))
    PrimaryButton(if (vm.launchBlocked) "Too heavy! Add thrust" else "Launch", Modifier.fillMaxWidth()) { vm.startFlight() }
    if (tooHeavy) Text("Too heavy to leave the pad: thrust must beat weight (TWR above 1).", style = Type.small.copy(color = Pal.bad), modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(12.dp))

    Panel(Modifier.fillMaxWidth()) {
        Text("Command pod", style = Type.h3)
        LabeledRow("Nose") {
            Parts.noses.filter { save.owns(Category.NOSES, it.id) }.forEach { n -> Chip(n.name, d.nose == n.id) { vm.setNose(n.id) } }
        }
        LabeledRow("Chute") {
            if (save.owns(Category.CHUTE, "chute")) Chip(if (d.chute) "Parachute fitted" else "No parachute", d.chute) { vm.toggleChute() }
            else Text("Unlock parachutes in R&D to bring the pod home.", style = Type.small)
        }
    }
    Spacer(Modifier.height(12.dp))

    for (i in d.stages.indices.reversed()) {
        val s = d.stages[i]
        val ss = st.stages[i]
        Panel(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Stage ${i + 1}", style = Type.h3)
                Spacer(Modifier.width(8.dp))
                Text(if (i == 0) "fires first" else "fires after stage $i", style = Type.small)
                Spacer1()
                if (d.stages.size > 1) SecondaryButton("Remove", color = Pal.dim) { vm.removeStage(i) }
            }
            LabeledRow("Engine") {
                Parts.engines.filter { save.owns(Category.ENGINES, it.id) }.forEach { e -> Chip(e.name, s.engine == e.id) { vm.setEngine(i, e.id) } }
            }
            LabeledRow("Tanks") {
                if (s.tanks.isEmpty()) Text("No fuel!", style = Type.small.copy(color = Pal.bad))
                s.tanks.forEachIndexed { j, t -> TankPill(Parts.tank(t).name) { vm.removeTank(i, j) } }
            }
            LabeledRow("${s.tanks.size}/$slots") {
                Parts.tanks.filter { save.owns(Category.TANKS, it.id) }.forEach { t -> Chip("+ ${t.name}", enabled = s.tanks.size < slots) { vm.addTank(i, t.id) } }
            }
            if (i == 0) LabeledRow("Fins") {
                Parts.fins.filter { save.owns(Category.FINS, it.id) }.forEach { f -> Chip(f.name, d.fins == f.id) { vm.setFins(f.id) } }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 6.dp)) {
                StatInline("Δv", "${ss.dvVac.roundToInt()} m/s")
                StatInline("TWR", "%.2f".format(ss.twr), if (i == 0 && ss.twr < 1) Pal.bad else Pal.ink)
                StatInline("Burn", "${ss.burn.roundToInt()} s")
                StatInline("Mass", "%.2f t".format(ss.m0))
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (d.stages.size < maxStages) {
        Chip("+ Add a stage on top") { vm.addStage() }
    } else {
        Text(if (maxStages == 1) "Single stage only. Buy Decouplers in R&D to stack stages." else "Stage limit reached. More decouplers in R&D.", style = Type.small)
    }
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("More parts in R&D.", style = Type.small)
        Spacer(Modifier.width(12.dp))
        Text("Reset to starter rocket", style = Type.small.copy(color = Pal.sky), modifier = Modifier.clickable { vm.resetDesign() }.padding(vertical = 12.dp))
    }
    Spacer(Modifier.height(24.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabeledRow(label: String, content: @Composable () -> Unit) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.small, modifier = Modifier.width(64.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun TankPill(name: String, onRemove: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFE8EEF0)).padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = Type.label.copy(color = Color(0xFF1B2A33), fontWeight = FontWeight.Bold))
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFC7D1D6)).clickable(onClick = onRemove)
                .semantics { contentDescription = "Remove $name" },
            contentAlignment = Alignment.Center,
        ) { Text("×", style = Type.button.copy(color = Color(0xFF1B2A33))) }
    }
}

@Composable
private fun StatInline(label: String, value: String, color: Color = Pal.ink) {
    Row {
        Text("$label ", style = Type.small)
        Text(value, style = Type.small.copy(color = color, fontWeight = FontWeight.Bold))
    }
}
