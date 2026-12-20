package com.apogee.game.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.apogee.game.sim.Flight
import com.apogee.game.sim.Moon
import com.apogee.game.sim.Planet
import com.apogee.game.sim.Prediction
import com.apogee.game.sim.elements
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

fun fmtDist(m: Double): String {
    if (!m.isFinite()) return "∞"
    val a = abs(m)
    return when {
        a < 1000 -> "${m.roundToLong()} m"
        a < 1e5 -> "%.1f km".format(m / 1000)
        a < 1e7 -> "%,d km".format((m / 1000).roundToLong())
        else -> "%.1f Mm".format(m / 1e6)
    }
}

fun fmtTime(t: Double): String {
    val s = t.toLong()
    val dd = s / 86400; val hh = (s / 3600) % 24; val mm = (s / 60) % 60; val ss = s % 60
    val sb = StringBuilder("T+ ")
    if (dd > 0) sb.append(dd).append("d ")
    if (hh > 0 || dd > 0) sb.append("%02d:".format(hh))
    sb.append("%02d:%02d".format(mm, ss))
    return sb.toString()
}

class MapCam(val x: Double, val y: Double, val scale: Double)

private val labelStyle = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp)

private fun DrawScope.label(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color) {
    val res = tm.measure(text, labelStyle.copy(color = color))
    drawRect(Color(0xBF060B12), Offset(x - 3, y - res.size.height * 0.85f), Size(res.size.width + 6f, res.size.height.toFloat()))
    drawText(res, topLeft = Offset(x, y - res.size.height * 0.85f))
}

fun DrawScope.drawMap(f: Flight, pred: Prediction?, mc: MapCam, tm: TextMeasurer) {
    val w = size.width; val h = size.height
    drawRect(Color(0xFF060B12))
    val cx = w / 2; val cy = h / 2; val s = mc.scale
    fun p2s(x: Double, y: Double) = Offset((cx + (x - mc.x) * s).toFloat(), (cy - (y - mc.y) * s).toFloat())

    // grid
    val step = 10.0.pow(floor(log10(200 * density / s)))
    val x0 = mc.x - cx / s; val y0 = mc.y - cy / s
    val gridCol = Color(0x0F7CC4FF)
    var gx = floor(x0 / step) * step
    while (gx < x0 + w / s) { val px = p2s(gx, 0.0).x; drawLine(gridCol, Offset(px, 0f), Offset(px, h), 1f); gx += step }
    var gy = floor(y0 / step) * step
    while (gy < y0 + h / s) { val py = p2s(0.0, gy).y; drawLine(gridCol, Offset(0f, py), Offset(w, py), 1f); gy += step }

    val pc = p2s(0.0, 0.0)
    drawCircle(Color(0x59B9B4AB), (Moon.ORBIT * s).toFloat(), pc, style = Stroke(1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 12f))))
    val rp = max(2.5f * density, (Planet.r * s).toFloat())
    drawCircle(Color(0x2E7CC4FF), max(3f * density, ((Planet.r + Planet.ATM) * s).toFloat()), pc)
    drawCircle(Art.ocean, rp, pc)
    val sw = max(1.5f, rp * 0.06f)
    val rr = rp - sw / 2
    for ((a, b) in LAND) drawArc(Art.grass, (-b * 180 / PI).toFloat(), ((b - a) * 180 / PI).toFloat(), false, Offset(pc.x - rr, pc.y - rr), Size(rr * 2, rr * 2), style = Stroke(sw))

    val mx = f.moon.x(f.t); val my = f.moon.y(f.t)
    val mp = p2s(mx, my)
    drawCircle(Color(0x40B9B4AB), (Moon.soi * s).toFloat(), mp, style = Stroke(1f))
    val rm = max(2.5f * density, (Moon.r * s).toFloat())
    drawCircle(Art.moon, rm, mp)
    label(tm, "Luna", mp.x + max(6f, rm) + 4, mp.y - 4, Color(0xFFB9B4AB))
    label(tm, "Terra", pc.x + max(6f, rp) + 4, pc.y - 4, Color(0xFF7CC4FF))

    val inMoon = hypot(f.x - mx, f.y - my) < Moon.soi
    if (pred != null && pred.count > 0) {
        val path = Path()
        val start = p2s(f.x, f.y)
        path.moveTo(start.x, start.y)
        val p = pred.pts
        for (i in 0 until pred.count) {
            val X = if (inMoon) p[i * 4 + 2] + mx else p[i * 4]
            val Y = if (inMoon) p[i * 4 + 3] + my else p[i * 4 + 1]
            val q = p2s(X, Y)
            path.lineTo(q.x, q.y)
        }
        drawPath(path, Art.accent, style = Stroke(2f * density, cap = StrokeCap.Round))
        if (pred.impact != null) {
            val last = pred.count - 1
            val X = if (inMoon) p[last * 4 + 2] + mx else pred.impactX
            val Y = if (inMoon) p[last * 4 + 3] + my else pred.impactY
            val ip = p2s(X, Y)
            val k = 5f * density
            drawLine(Color(0xFFFF2D2D), Offset(ip.x - k, ip.y - k), Offset(ip.x + k, ip.y + k), 2f * density)
            drawLine(Color(0xFFFF2D2D), Offset(ip.x + k, ip.y - k), Offset(ip.x - k, ip.y + k), 2f * density)
            label(tm, "Impact", ip.x + 8 * density, ip.y + 4, Color(0xFFFF6B6B))
        }
        if (!inMoon && pred.closestD < Moon.soi * 1.5) {
            val g = p2s(pred.closestMx, pred.closestMy)
            drawCircle(Color(0xB3B9B4AB), rm, g, style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
            val q = p2s(pred.closestX, pred.closestY)
            drawCircle(Color(0xFFFFD34A), 4f * density, q)
            label(tm, "Encounter " + fmtDist(pred.closestD - Moon.r), q.x + 8 * density, q.y + 4, Color(0xFFFFD34A))
        }
    }
    // apsides
    val d = f.dominant()
    val el = elements(f.x - d.cx, f.y - d.cy, f.vx - d.cvx, f.vy - d.cvy, d.body.gm)
    if (f.landedOn == null && el.e < 0.98) {
        for ((r, ang, name) in listOf(Triple(el.apo, el.argp + PI, "Ap"), Triple(el.peri, el.argp, "Pe"))) {
            val a = p2s(d.cx + r * cos(ang), d.cy + r * sin(ang))
            drawCircle(Color(0xFF7CC4FF), 3.5f * density, a)
            label(tm, name + " " + fmtDist(r - d.body.r), a.x + 7 * density, a.y - 6, Color(0xFF7CC4FF))
        }
    }
    // rocket marker
    val rp2 = p2s(f.x, f.y)
    val dens = density
    withTransform({ translate(rp2.x, rp2.y); rotateRad(-f.angle.toFloat(), Offset.Zero); scale(dens, dens, Offset.Zero) }) {
        drawPath(Path().apply { moveTo(9f, 0f); lineTo(-6f, 5f); lineTo(-3f, 0f); lineTo(-6f, -5f); close() }, Color.White)
    }
}

/** Attitude dial: sky above, ground below; needle = heading, yellow marks = prograde/retrograde. */
fun DrawScope.drawDial(f: Flight) {
    val sz = size.minDimension
    val c = Offset(size.width / 2, size.height / 2)
    val r = sz / 2 - 3
    val d = f.dominant()
    val up = atan2(f.y - d.cy, f.x - d.cx)
    val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    clipPath(clip) {
        drawRect(Brush.verticalGradient(0f to Color(0xFF2D6FB3), 0.5f to Color(0xFF5AA2E6), 0.5f to Color(0xFF6B5A44), 1f to Color(0xFF3D3225), startY = c.y - r, endY = c.y + r))
        for (k in -2..2) if (k != 0) drawLine(Color(0x40FFFFFF), Offset(c.x - r * 0.3f, c.y - k * r * 0.33f), Offset(c.x + r * 0.3f, c.y - k * r * 0.33f), 1f)
    }
    drawCircle(Color(0xFFE8F1F2), r, c, style = Stroke(2f * density / 1.5f))
    fun toDial(a: Double): Offset { val rel = a - up + PI / 2; return Offset((c.x + cos(rel) * r * 0.72).toFloat(), (c.y - sin(rel) * r * 0.72).toFloat()) }
    val vx = f.vx - d.cvx; val vy = f.vy - d.cvy
    val sw = 2f * density / 1.5f
    if (hypot(vx, vy) > 1 && f.landedOn == null) {
        val pro = atan2(vy, vx)
        val p = toDial(pro)
        val k = 6f * density / 1.5f
        val gold = Color(0xFFFFD34A)
        drawCircle(gold, k, p, style = Stroke(sw))
        drawLine(gold, Offset(p.x - 2 * k, p.y), Offset(p.x - k, p.y), sw)
        drawLine(gold, Offset(p.x + k, p.y), Offset(p.x + 2 * k, p.y), sw)
        drawLine(gold, Offset(p.x, p.y - k), Offset(p.x, p.y - 1.8f * k), sw)
        val q = toDial(pro + PI)
        drawCircle(gold, k, q, style = Stroke(sw))
        drawLine(gold, Offset(q.x - k * 0.66f, q.y - k * 0.66f), Offset(q.x + k * 0.66f, q.y + k * 0.66f), sw)
        drawLine(gold, Offset(q.x + k * 0.66f, q.y - k * 0.66f), Offset(q.x - k * 0.66f, q.y + k * 0.66f), sw)
    }
    val rel = f.angle - up + PI / 2
    drawLine(
        Art.accent,
        Offset((c.x - cos(rel) * r * 0.25).toFloat(), (c.y + sin(rel) * r * 0.25).toFloat()),
        Offset((c.x + cos(rel) * r * 0.82).toFloat(), (c.y - sin(rel) * r * 0.82).toFloat()),
        3f * density / 1.5f, cap = StrokeCap.Round,
    )
    drawCircle(Art.accent, 4f * density / 1.5f, c)
}
