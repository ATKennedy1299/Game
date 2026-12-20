package com.apogee.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.apogee.game.game.GameViewModel
import com.apogee.game.render.fmtDist
import com.apogee.game.sim.Category
import com.apogee.game.sim.Milestones
import com.apogee.game.sim.Moon
import com.apogee.game.sim.Parts
import com.apogee.game.sim.Upgrades
import kotlin.math.log10
import kotlin.math.roundToInt

private class ShopItem(
    val key: String, val name: String, val blurb: String, val specs: List<String>,
    val cost: Int?, val owned: Boolean, val pips: Pair<Int, Int>? = null, val buyLabel: String = "Unlock", val onBuy: () -> Unit,
)

@Composable
fun RndScreen(vm: GameViewModel) {
    val s = vm.save
    val upgrades = Upgrades.all.map { u ->
        val lvl = s.upgradeLevel(u.id)
        val max = u.values.size - 1
        ShopItem(
            "u." + u.id, u.name, u.blurb,
            listOfNotNull("Now: " + u.fmt(u.values[lvl]), if (lvl < max) "Next: " + u.fmt(u.values[lvl + 1]) else null),
            u.costs.getOrNull(lvl), lvl >= max, lvl to u.values.size, "Buy",
        ) { vm.buyUpgrade(u.id) }
    }
    val engines = Parts.engines.map { e ->
        ShopItem("e." + e.id, e.name, e.blurb, listOf("${e.thrust.roundToInt()} kN", "Isp ${e.ispAtm.roundToInt()} / ${e.ispVac.roundToInt()} s", "${e.mass} t"),
            e.cost, s.owns(Category.ENGINES, e.id)) { vm.buyPart(Category.ENGINES, e.id) }
    }
    val tanks = Parts.tanks.map { t ->
        ShopItem("t." + t.id, t.name, "", listOf("${t.fuel} t fuel", "${t.dry} t empty"), t.cost, s.owns(Category.TANKS, t.id)) { vm.buyPart(Category.TANKS, t.id) }
    }
    val aero = Parts.noses.filter { it.id != "none" }.map { n ->
        ShopItem("n." + n.id, n.name, "Cuts drag to ${(n.cd * 100).roundToInt()}%.", listOf("${n.mass} t"), n.cost, s.owns(Category.NOSES, n.id)) { vm.buyPart(Category.NOSES, n.id) }
    } + Parts.fins.filter { it.id != "none" }.map { f ->
        ShopItem("f." + f.id, f.name, "Keeps the nose pointed into the wind and helps steering in air.", listOf("Stability ${f.stab}", "Steering ${f.ctrl}"),
            f.cost, s.owns(Category.FINS, f.id)) { vm.buyPart(Category.FINS, f.id) }
    } + ShopItem("c", "Parachute", "Lands the pod gently. Opens below about 8 kPa of air pressure. Safe landings pay ×1.25.", listOf("${Parts.CHUTE_MASS} t"),
        Parts.CHUTE_COST, s.owns(Category.CHUTE, "chute")) { vm.buyPart(Category.CHUTE, "chute") }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(260.dp),
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Research & development", style = Type.hero)
                Spacer(Modifier.height(4.dp))
                Row {
                    Text("Funds: ", style = Type.small)
                    Text(money(s.cash), style = Type.small.copy(color = Pal.gold))
                    Text(". Every flight pays for altitude and speed; first-time milestones pay big.", style = Type.small)
                }
            }
        }
        section("Upgrades", upgrades, s.cash)
        section("Engines", engines, s.cash)
        section("Fuel tanks", tanks, s.cash)
        section("Aerodynamics & recovery", aero, s.cash)
    }
}

private fun LazyGridScope.section(title: String, items: List<ShopItem>, cash: Long) {
    item(span = { GridItemSpan(maxLineSpan) }) { Text(title, style = Type.h3.copy(color = Pal.sky), modifier = Modifier.padding(top = 14.dp)) }
    items(items.size, key = { items[it].key }) { ShopCard(items[it], cash) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShopCard(item: ShopItem, cash: Long) {
    Panel(Modifier.fillMaxWidth()) {
        Text(item.name, style = Type.h3)
        item.pips?.let { (lvl, n) -> Spacer(Modifier.height(6.dp)); Pips(lvl, n) }
        if (item.blurb.isNotEmpty()) Text(item.blurb, style = Type.small, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { item.specs.forEach { Tag(it) } }
        Spacer(Modifier.height(8.dp))
        if (item.owned || item.cost == null) {
            Text(if (item.pips != null) "Maxed out" else "Owned", style = Type.button.copy(color = Pal.good), modifier = Modifier.padding(vertical = 12.dp))
        } else {
            val can = cash >= item.cost
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.fillMaxWidth().height(46.dp).clip(shape).background(if (can) Pal.accent else Pal.panel2)
                    .clickable(enabled = can, role = Role.Button, onClick = item.onBuy),
                contentAlignment = Alignment.Center,
            ) { Text("${item.buyLabel} ${money(item.cost)}", style = Type.button.copy(color = if (can) Color.White else Pal.dim)) }
        }
    }
}

@Composable
fun RecordsScreen(vm: GameViewModel) {
    val s = vm.save
    var armed by remember { mutableStateOf(false) }
    val done = Milestones.all.count { it.id in s.milestones }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 1000.dp)) {
        Text("Flight records", style = Type.hero)
        Spacer(Modifier.height(10.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BigStat("${s.records.flights}", "Flights", valueStyle = Type.hero)
            BigStat(fmtDist(s.records.maxAlt), "Best altitude", valueStyle = Type.hero)
            BigStat("%,d m/s".format(s.records.maxSpeed.roundToInt()), "Top speed", valueStyle = Type.hero)
            BigStat("$done/${Milestones.all.size}", "Milestones", valueStyle = Type.hero)
        }
        Spacer(Modifier.height(14.dp))
        for ((name, a) in listOf("Space" to 70e3, "Orbit" to 150e3, "High orbit" to 1e6, "Luna" to Moon.ORBIT - Moon.r)) {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = Type.label, modifier = Modifier.width(96.dp))
                Bar((log10(1 + s.records.maxAlt) / log10(1 + a)).toFloat(), Pal.accent, Modifier.weight(1f), track = Pal.panel2, h = 14.dp)
                Text(fmtDist(a), style = Type.small, modifier = Modifier.width(90.dp).padding(start = 10.dp), textAlign = TextAlign.End)
            }
        }
        Text("Milestones", style = Type.h3.copy(color = Pal.sky), modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        for (m in Milestones.all) {
            val got = m.id in s.milestones
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(10.dp)).background(Pal.panel)
                    .border(1.dp, Pal.line, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).background(if (got) Pal.good else Color.Transparent)
                        .border(2.dp, if (got) Pal.good else Pal.line, RoundedCornerShape(13.dp)),
                    contentAlignment = Alignment.Center,
                ) { if (got) Text("✓", style = Type.button.copy(color = Pal.bg)) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(m.name, style = Type.button)
                    Text(m.desc, style = Type.small)
                }
                Text(money(m.reward), style = Type.h3.copy(color = if (got) Pal.dim else Pal.gold))
            }
        }
        Text("Settings", style = Type.h3.copy(color = Pal.sky), modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(if (s.muted) "Sound: off" else "Sound: on", !s.muted) { vm.toggleMute() }
            Chip(if (s.haptics) "Vibration: on" else "Vibration: off", s.haptics) { vm.toggleHaptics() }
        }
        Spacer(Modifier.height(10.dp))
        SecondaryButton(if (armed) "Tap again to erase everything" else "Erase progress", color = if (armed) Pal.bad else Pal.dim) {
            if (!armed) armed = true else { armed = false; vm.eraseProgress() }
        }
        Spacer(Modifier.height(40.dp))
    }
}
