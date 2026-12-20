package com.apogee.game.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import com.apogee.game.sim.Body
import com.apogee.game.sim.Flight
import com.apogee.game.sim.Planet
import com.apogee.game.sim.density
import com.apogee.game.sim.wrapAngle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Follows the rocket. [scale] is pixels per metre, [rot] turns the world so local "up" points up the screen. */
class Camera {
    var x = 0.0
    var y = 0.0
    var rot = 0.0
    var scale = 1.0
    var w = 1f
    var h = 1f

    fun toScreen(wx: Double, wy: Double): Offset {
        val dx = wx - x; val dy = wy - y
        val c = cos(rot); val s = sin(rot)
        val rx = dx * c + dy * s
        val ry = -dx * s + dy * c
        return Offset((w / 2 + rx * scale).toFloat(), (h / 2 - ry * scale).toFloat())
    }
}

class Particle(
    var x: Double, var y: Double, var vx: Double, var vy: Double,
    var r: Double, val grow: Double, val life: Double, val alpha: Float, val color: Color,
) {
    var age = 0.0
}

/** Surface arcs (radians) that are land rather than ocean. The pad sits at π/2. */
val LAND = listOf(0.95 to 2.45, 3.1 to 3.7, 4.3 to 5.5)

fun isLand(phi: Double): Boolean {
    val p = ((phi % (2 * PI)) + 2 * PI) % (2 * PI)
    return LAND.any { (a, b) -> p in a..b }
}

private class Star(val a: Float, val r: Float, val s: Float)
private val stars = List(260) { Star(Random.nextFloat() * 6.2832f, sqrt(Random.nextFloat()), Random.nextFloat()) }

private class Cloud(val phi: Double, val alt: Double, val w: Double, val k: Float)
private val clouds: List<Cloud> = run {
    var seed = 7L
    fun rnd(): Double { seed = (seed * 16807) % 2147483647; return seed / 2147483647.0 }
    List(900) { i -> Cloud(PI / 2 + (rnd() - 0.5) * 1.2 + if (i > 500) rnd() * 6.28 else 0.0, 1200 + rnd() * 8500, 150 + rnd() * 700, rnd().toFloat()) }
}
private val craters = listOf(Triple(0.3f, 0.2f, 0.18f), Triple(-0.4f, -0.3f, 0.12f), Triple(0.1f, -0.55f, 0.09f), Triple(-0.25f, 0.5f, 0.14f), Triple(0.55f, -0.15f, 0.08f), Triple(-0.6f, 0.05f, 0.07f))

private fun deg(rad: Double) = (rad * 180 / PI).toFloat()

/** Returns sky brightness 0..1. */
fun DrawScope.drawSky(cam: Camera, f: Flight): Float {
    val b = min(1.0, density(f.altitude()) / Planet.RHO0).pow(0.32).toFloat()
    drawRect(Brush.verticalGradient(listOf(lerp(Color(0xFF05070D), Color(0xFF3D8FE0), b), lerp(Color(0xFF0A0F1C), Color(0xFFBFE3FF), b))))
    val sa = max(0f, 1f - b * 2.2f)
    if (sa > 0f) {
        val rr = hypot(cam.w, cam.h) / 2
        for (s in stars) {
            val a = s.a - cam.rot.toFloat() * 0.15f
            val sz = if (s.s > 0.85f) 2.2f * density / 1.5f else 1.2f * density / 1.5f
            drawRect(
                if (s.s > 0.92f) Color(0xFFFFD9C7) else Color.White,
                Offset(cam.w / 2 + cos(a) * s.r * rr, cam.h / 2 + sin(a) * s.r * rr), Size(sz, sz),
                alpha = sa * (0.35f + s.s * 0.65f),
            )
        }
    }
    return b
}

fun DrawScope.drawBody(cam: Camera, body: Body, cx: Double, cy: Double, isPlanet: Boolean) {
    val sc = cam.toScreen(cx, cy)
    val rpx = (body.r * cam.scale).toFloat()
    val diag = hypot(cam.w, cam.h)
    if (hypot(sc.x - cam.w / 2, sc.y - cam.h / 2) - rpx > diag) return
    if (rpx < 4e4f) {
        if (isPlanet) {
            val ar = ((body.r + Planet.ATM) * cam.scale).toFloat()
            drawCircle(
                Brush.radialGradient(0f to Color(0x8C7CC4FF), (rpx * 0.98f / ar) to Color(0x8C7CC4FF), 1f to Color(0x007CC4FF), center = sc, radius = ar),
                ar, sc,
            )
        }
        val fill = if (isPlanet) Brush.radialGradient(listOf(Color(0xFF4F8FD6), Art.oceanDeep), Offset(sc.x - rpx * 0.3f, sc.y - rpx * 0.3f), rpx * 1.3f)
        else Brush.radialGradient(listOf(Color(0xFFD6D1C8), Art.moonDark), Offset(sc.x - rpx * 0.3f, sc.y - rpx * 0.3f), rpx * 1.3f)
        drawCircle(fill, rpx, sc)
        val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(sc, rpx)) }
        clipPath(clip) {
            if (isPlanet) {
                val sw = max(2f, rpx * 0.05f)
                val rr = rpx - sw / 2
                for ((a, b) in LAND) {
                    drawArc(Art.grass, deg(-(b - cam.rot)), deg(b - a), false, Offset(sc.x - rr, sc.y - rr), Size(rr * 2, rr * 2), style = Stroke(sw))
                }
            } else {
                val c = cos(cam.rot).toFloat(); val s = sin(cam.rot).toFloat()
                for ((u, v, r) in craters) {
                    val ux = u * c + v * s; val vy = -u * s + v * c
                    drawCircle(Color(0x59504C46), r * rpx, Offset(sc.x + ux * rpx, sc.y - vy * rpx))
                }
            }
        }
        return
    }
    // Close up: draw the local surface as a polygon.
    val phi0 = atan2(cam.y - cy, cam.x - cx)
    val span = min(PI, (diag / cam.scale) / body.r * 1.5 + 1e-4)
    val n = 96
    val depth = max(diag / cam.scale * 3, 10.0)
    fun ring(rad: Double) = Array(n + 1) { i -> val p = phi0 - span + 2 * span * i / n; cam.toScreen(cx + rad * cos(p), cy + rad * sin(p)) }
    fun poly(a: Array<Offset>, b: Array<Offset>, color: Color) {
        val path = Path()
        a.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
        for (i in b.indices.reversed()) path.lineTo(b[i].x, b[i].y)
        path.close()
        drawPath(path, color)
    }
    val top = ring(body.r)
    val bottom = ring(max(body.r - depth, 1.0))
    if (isPlanet) {
        val land = isLand(phi0)
        poly(top, bottom, if (land) Art.dirt else Art.oceanDeep)
        poly(top, ring(body.r - min(depth, 40 / cam.scale + 2)), if (land) Art.grass else Art.ocean)
    } else {
        poly(top, bottom, Art.moonDark)
        poly(top, ring(body.r - min(depth, 30 / cam.scale + 1)), Art.moon)
    }
}

/** Launch pad, tower, hills, trees and a control building around the pad at (0, R). */
fun DrawScope.drawPad(cam: Camera) {
    if (cam.scale < 0.05) return
    val s = cam.toScreen(0.0, Planet.r)
    val k = cam.scale.toFloat()
    withTransform({
        translate(s.x, s.y)
        rotateRad(cam.rot.toFloat(), Offset.Zero)
        scale(k, -k, Offset.Zero)
    }) {
        drawRect(Color(0xFF8F969B), Offset(-14f, -1.2f), Size(28f, 1.2f))
        drawRect(Color(0xFF6F777D), Offset(-14f, -1.2f), Size(28f, 0.25f))
        drawRect(Art.tower, Offset(-9.5f, 0f), Size(1.2f, 34f))
        drawRect(Art.tower, Offset(-6.7f, 0f), Size(1.2f, 34f))
        var yy = 0f
        while (yy < 33f) {
            drawLine(Art.tower, Offset(-9.5f, yy), Offset(-5.5f, yy + 3f), 0.35f)
            drawLine(Art.tower, Offset(-5.5f, yy), Offset(-9.5f, yy + 3f), 0.35f)
            yy += 3f
        }
        drawRect(Art.tower, Offset(-10.5f, 33f), Size(5f, 1.2f))
        for ((u, w, hh) in listOf(Triple(-260f, 220f, 40f), Triple(-120f, 90f, 14f), Triple(180f, 260f, 55f), Triple(420f, 160f, 24f), Triple(-520f, 300f, 70f))) {
            drawPath(Path().apply { moveTo(u - w, -1f); quadraticBezierTo(u, hh * 2, u + w, -1f); close() }, Art.grassDark)
        }
        for (i in 0 until 26) {
            val u = (if (i % 2 == 1) 1 else -1) * (40f + ((i * 73) % 300))
            val th = 6f + (i * 37) % 7
            drawPath(Path().apply { moveTo(u - 2.2f, 0f); lineTo(u, th); lineTo(u + 2.2f, 0f); close() }, Art.tree)
        }
        drawRect(Color(0xFFD9DEE1), Offset(60f, 0f), Size(26f, 9f))
        for (i in 0 until 5) drawRect(Color(0xFF20303F), Offset(62f + i * 5f, 4f), Size(3f, 2.5f))
    }
}

fun DrawScope.drawClouds(cam: Camera) {
    if (cam.scale < 0.004) return
    val viewR = hypot(cam.w, cam.h) / cam.scale
    val camPhi = atan2(cam.y, cam.x)
    val camR = hypot(cam.x, cam.y)
    if (camR - Planet.r > 20000 + viewR) return
    for (c in clouds) {
        if (abs(wrapAngle(c.phi - camPhi)) * Planet.r > viewR + c.w) continue
        val r = Planet.r + c.alt
        val wx = r * cos(c.phi); val wy = r * sin(c.phi)
        if (hypot(wx - cam.x, wy - cam.y) > viewR + c.w) continue
        val s = cam.toScreen(wx, wy)
        val w = (c.w * cam.scale).toFloat()
        val hg = w * 0.22f
        val col = Color.White.copy(alpha = 0.55f + c.k * 0.3f)
        withTransform({ translate(s.x, s.y); rotateRad((cam.rot - c.phi + PI / 2).toFloat(), Offset.Zero) }) {
            drawOval(col, Offset(-w / 2, -hg), Size(w, hg * 2))
            drawOval(col, Offset(-w * 0.2f - w * 0.25f, -hg * 0.6f - hg * 0.9f), Size(w * 0.5f, hg * 1.8f))
            drawOval(col, Offset(w * 0.15f - w * 0.3f, -hg * 0.5f - hg), Size(w * 0.6f, hg * 2))
        }
    }
}

fun DrawScope.drawParticles(cam: Camera, parts: List<Particle>) {
    for (p in parts) {
        val s = cam.toScreen(p.x, p.y)
        val r = max(1.0, p.r * cam.scale).toFloat()
        if (s.x < -r || s.y < -r || s.x > cam.w + r || s.y > cam.h + r) continue
        val a = max(0f, p.alpha * (1f - (p.age / p.life).toFloat()))
        drawCircle(p.color, r, s, alpha = a)
    }
}

class Placement(val center: Offset, val icon: Boolean, val scale: Float)

/** Draws [block] in rocket-local metres (y up along the rocket) at a world position. */
fun DrawScope.atRocket(cam: Camera, wx: Double, wy: Double, angle: Double, l: RocketLayout, minPx: Float, block: DrawScope.() -> Unit): Placement {
    val s = cam.toScreen(wx, wy)
    var sc = cam.scale.toFloat()
    var icon = false
    if (l.h * sc < minPx) { sc = minPx / l.h; icon = true }
    withTransform({
        translate(s.x, s.y)
        scale(1f, -1f, Offset.Zero)
        rotateRad((angle - cam.rot - PI / 2).toFloat(), Offset.Zero)
        if (icon) translate(0f, -l.h * sc * 0.5f)
        scale(sc, sc, Offset.Zero)
    }) { block() }
    return Placement(s, icon, sc)
}
