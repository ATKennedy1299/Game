package com.apogee.game.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.apogee.game.sim.Parts
import kotlin.random.Random

/** Colours shared by all renderers. */
object Art {
    val accent = Color(0xFFFF5A36)
    val grass = Color(0xFF4F9A4C)
    val grassDark = Color(0xFF3B7A3B)
    val tree = Color(0xFF2F6A35)
    val dirt = Color(0xFF6B5A44)
    val ocean = Color(0xFF2F6FB3)
    val oceanDeep = Color(0xFF1F4F88)
    val moon = Color(0xFFB9B4AB)
    val moonDark = Color(0xFF8D887F)
    val steel = Color(0xFF2B3138)
    val tower = Color(0xFFC0392B)
}

enum class PartKind { ENGINE, TANK, MOUNT, DEC, FINS, POD, CHUTE, NOSE }

/** A part placed on the rocket: [y] is metres up from the nozzle exit. */
data class PlacedPart(val kind: PartKind, val id: String, val y: Float, val h: Float, val w: Float, val stage: Int)

class RocketLayout(val parts: List<PlacedPart>, val h: Float, val w: Float)

data class LayoutStage(val engine: String, val tanks: List<String>, val fins: String)
data class TopSpec(val nose: String, val chute: Boolean)

fun layoutRocket(stages: List<LayoutStage>, top: TopSpec?): RocketLayout {
    val parts = ArrayList<PlacedPart>()
    var y = 0f
    stages.forEachIndexed { i, s ->
        val e = Parts.engine(s.engine)
        val w = (s.tanks.map { Parts.tank(it).w } + e.w + 2.5).max().toFloat()
        parts += PlacedPart(PartKind.ENGINE, s.engine, y, e.bell.toFloat(), e.w.toFloat(), i)
        val engineTop = y + e.bell.toFloat()
        y = engineTop
        s.tanks.forEach { t ->
            val tk = Parts.tank(t)
            parts += PlacedPart(PartKind.TANK, t, y, tk.h.toFloat(), tk.w.toFloat(), i)
            y += tk.h.toFloat()
        }
        if (s.tanks.isEmpty()) { parts += PlacedPart(PartKind.MOUNT, "", y, 0.4f, w, i); y += 0.4f }
        if (s.fins != "none") parts += PlacedPart(PartKind.FINS, s.fins, engineTop - 0.4f, 2.4f, w, i)
        if (i < stages.size - 1 || top != null) { parts += PlacedPart(PartKind.DEC, "", y, 0.3f, w + 0.2f, i); y += 0.3f }
    }
    if (top != null) {
        parts += PlacedPart(PartKind.POD, "", y, 2f, 2.5f, -1); y += 2f
        if (top.chute) { parts += PlacedPart(PartKind.CHUTE, "", y, 0.45f, 1.1f, -1); y += 0.45f }
        if (top.nose != "none") {
            val n = Parts.nose(top.nose)
            parts += PlacedPart(PartKind.NOSE, top.nose, y, n.h.toFloat(), if (top.chute) 1.1f else 1.2f, -1)
            y += n.h.toFloat()
        }
    }
    return RocketLayout(parts, y, (parts.maxOfOrNull { it.w } ?: 2.5f).coerceAtLeast(2.5f))
}

private fun quad(a: Offset, b: Offset, c: Offset, d: Offset) = Path().apply {
    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
}

/**
 * Draws the rocket in local metres with +y pointing up along the rocket (the caller flips the canvas).
 * [flame] is throttle 0..1, [rho] is air density relative to sea level, [chuteOut] is canopy openness.
 */
fun DrawScope.drawRocket(l: RocketLayout, flame: Float = 0f, rho: Float = 0f, chuteOut: Float = 0f) {
    if (flame > 0f) l.parts.firstOrNull { it.kind == PartKind.ENGINE }?.let { drawFlame(it, flame, rho) }
    for (p in l.parts) {
        val x = -p.w / 2
        when (p.kind) {
            PartKind.ENGINE -> {
                val e = Parts.engine(p.id)
                val tw = p.w * 0.42f
                val bw = p.w * if (e.ispVac > 330) 0.9f else 0.72f
                drawRect(Art.steel, Offset(-tw / 2 - 0.15f, p.y + p.h * 0.72f), Size(tw + 0.3f, p.h * 0.28f))
                drawPath(
                    quad(Offset(-tw / 2, p.y + p.h * 0.75f), Offset(tw / 2, p.y + p.h * 0.75f), Offset(bw / 2, p.y), Offset(-bw / 2, p.y)),
                    Brush.horizontalGradient(listOf(Color(0xFF30363D), Color(0xFF77818A), Color(0xFF262B31)), -bw / 2, bw / 2),
                )
                drawRect(Color(0xFFC45A2C), Offset(-bw / 2, p.y), Size(bw, maxOf(0.08f, p.h * 0.05f)))
            }
            PartKind.TANK -> {
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color(0xFF9AA6AE), 0.35f to Color(0xFFF4F7F8), 0.7f to Color(0xFFDFE5E8), 1f to Color(0xFF8C979F),
                        startX = x, endX = x + p.w,
                    ),
                    Offset(x, p.y), Size(p.w, p.h),
                )
                drawRect(Color(0x2E000000), Offset(x, p.y), Size(p.w, 0.06f))
                if (p.id == "tower" || p.id == "silo") {
                    val n = if (p.id == "tower") 4 else 2
                    val sh = p.h / (n * 2)
                    for (k in 0 until n * 2) drawRect(Color(0xFF1D2329), Offset(x + if (k % 2 == 1) p.w / 2 else 0f, p.y + k * sh), Size(p.w / 2, sh))
                } else {
                    drawRect(Art.accent, Offset(x, p.y + p.h * 0.62f), Size(p.w, minOf(0.35f, p.h * 0.18f)))
                }
            }
            PartKind.MOUNT -> drawRect(Color(0xFF4A535C), Offset(x, p.y), Size(p.w, p.h))
            PartKind.DEC -> {
                drawRect(Art.steel, Offset(x, p.y), Size(p.w, p.h))
                for (k in 0 until 4) drawRect(Color(0xFFE7C34A), Offset(x + k * p.w / 4 + 0.1f, p.y + 0.08f), Size(p.w / 8, p.h - 0.16f))
            }
            PartKind.FINS -> {
                val f = Parts.fin(p.id)
                val span = if (p.id == "delta") 2.0f else 1.3f
                val hw = p.w / 2
                val tip = 0.9f * if (f.stab > 1) 1f else 0.6f
                for (sgn in intArrayOf(-1, 1)) {
                    drawPath(
                        quad(Offset(sgn * hw, p.y + p.h), Offset(sgn * (hw + span), p.y - 0.3f), Offset(sgn * (hw + span), p.y - tip), Offset(sgn * hw, p.y)),
                        Art.accent,
                    )
                }
            }
            PartKind.POD -> {
                drawPath(
                    quad(Offset(-1.25f, p.y), Offset(1.25f, p.y), Offset(0.6f, p.y + p.h), Offset(-0.6f, p.y + p.h)),
                    Brush.horizontalGradient(listOf(Color(0xFF7B868E), Color(0xFFE3E8EB), Color(0xFF6D7880)), -1.25f, 1.25f),
                )
                drawRect(Color(0xFF5B3A2C), Offset(-1.25f, p.y), Size(2.5f, 0.2f))
                drawCircle(Color(0xFF20303F), 0.34f, Offset(0f, p.y + p.h * 0.55f))
                drawCircle(Color(0xB37CC4FF), 0.12f, Offset(-0.1f, p.y + p.h * 0.6f))
            }
            PartKind.CHUTE -> if (chuteOut <= 0f) {
                drawRect(Color(0xFFF28A1E), Offset(-0.55f, p.y), Size(1.1f, p.h))
                drawRect(Color(0xFFC96A10), Offset(-0.55f, p.y + p.h - 0.1f), Size(1.1f, 0.1f))
            }
            PartKind.NOSE -> {
                val path = Path().apply {
                    moveTo(-p.w / 2, p.y)
                    if (p.id == "ogive") {
                        quadraticBezierTo(-p.w / 2, p.y + p.h * 0.7f, 0f, p.y + p.h)
                        quadraticBezierTo(p.w / 2, p.y + p.h * 0.7f, p.w / 2, p.y)
                    } else {
                        lineTo(0f, p.y + p.h); lineTo(p.w / 2, p.y)
                    }
                    close()
                }
                drawPath(path, Art.accent)
            }
        }
    }
    if (chuteOut > 0f) drawCanopy(l, chuteOut)
}

private fun DrawScope.drawCanopy(l: RocketLayout, open: Float) {
    val topY = l.h
    val s = 0.3f + 0.7f * open
    val r = 5f * s
    val cy = topY + 10f * s
    for (k in floatArrayOf(-1f, -0.5f, 0.5f, 1f)) drawLine(Color(0xB3F0F0F0), Offset(0f, topY), Offset(k * r, cy), 0.06f)
    val outer = Path().apply {
        moveTo(-r, cy)
        quadraticBezierTo(-r, cy + r * 1.1f, 0f, cy + r * 1.1f)
        quadraticBezierTo(r, cy + r * 1.1f, r, cy)
        quadraticBezierTo(0f, cy + r * 0.35f, -r, cy)
        close()
    }
    drawPath(outer, Color(0xFFF28A1E))
    val stripe = Path().apply {
        moveTo(-r * 0.35f, cy + r * 0.2f)
        quadraticBezierTo(-r * 0.3f, cy + r * 1.05f, 0f, cy + r * 1.1f)
        quadraticBezierTo(r * 0.3f, cy + r * 1.05f, r * 0.35f, cy + r * 0.2f)
        close()
    }
    drawPath(stripe, Color(0xFFFFF3E0))
}

private fun DrawScope.drawFlame(eng: PlacedPart, throttle: Float, rho: Float) {
    val vac = 1f - rho
    val base = eng.w * 0.7f
    val len = (3f + 9f * throttle) * (eng.h / 1.6f) * (0.9f + Random.nextFloat() * 0.2f)
    val wid = base * (1f + vac * 1.4f)
    val path = Path().apply {
        moveTo(-base / 2, 0.05f)
        quadraticBezierTo(-wid / 2, -len * 0.35f, 0f, -len)
        quadraticBezierTo(wid / 2, -len * 0.35f, base / 2, 0.05f)
        close()
    }
    drawPath(
        path,
        Brush.verticalGradient(
            0f to Color(0xFFFFFFEB), 0.18f to Color(0xF2FFD678), 0.55f to Color(0x99FF6E28), 1f to Color(0x00FF3C14),
            startY = 0f, endY = -len,
        ),
    )
}

/** Thin outline used for "icon mode" when the rocket is too small to see. */
fun DrawScope.drawIconRing(center: Offset) = drawCircle(Color(0x59FFFFFF), 22f * density, center, style = Stroke(1f * density))
