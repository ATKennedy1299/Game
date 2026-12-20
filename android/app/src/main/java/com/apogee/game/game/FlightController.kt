package com.apogee.game.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import com.apogee.game.audio.SoundEngine
import com.apogee.game.data.SaveData
import com.apogee.game.render.Camera
import com.apogee.game.render.LayoutStage
import com.apogee.game.render.MapCam
import com.apogee.game.render.Particle
import com.apogee.game.render.RocketLayout
import com.apogee.game.render.TopSpec
import com.apogee.game.render.atRocket
import com.apogee.game.render.drawBody
import com.apogee.game.render.drawClouds
import com.apogee.game.render.drawIconRing
import com.apogee.game.render.drawMap
import com.apogee.game.render.drawPad
import com.apogee.game.render.drawParticles
import com.apogee.game.render.drawRocket
import com.apogee.game.render.drawSky
import com.apogee.game.render.fmtDist
import com.apogee.game.render.fmtTime
import com.apogee.game.render.layoutRocket
import com.apogee.game.sim.BodyId
import com.apogee.game.sim.EndKind
import com.apogee.game.sim.Flight
import com.apogee.game.sim.FlightEvent
import com.apogee.game.sim.G0
import com.apogee.game.sim.Hold
import com.apogee.game.sim.Milestones
import com.apogee.game.sim.Moon
import com.apogee.game.sim.Planet
import com.apogee.game.sim.Prediction
import com.apogee.game.sim.density
import com.apogee.game.sim.elements
import com.apogee.game.sim.flightEarnings
import com.apogee.game.sim.predict
import com.apogee.game.sim.wrapAngle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Action { STAGE, CHUTE, THR_UP, THR_DOWN, FULL, CUT, WARP_UP, WARP_DOWN, MAP, PRO, RETRO, FREE, PAUSE }
enum class ToastKind { NORMAL, MILESTONE, BAD }
enum class Buzz { TICK, THUD, CRASH, GOOD }

data class Toast(val id: Long, val text: String, val kind: ToastKind, val born: Long)

data class StageRow(val label: String, val engine: String, val pct: Float, val current: Boolean)

data class HudState(
    val altLabel: String = "Altitude",
    val alt: String = "0 m",
    val speed: String = "0 m/s",
    val vertical: String = "+0 m/s",
    val apo: String = "—",
    val peri: String = "—",
    val dv: String = "0 / 0",
    val twr: String = "0.00",
    val q: String = "0.0 / 30 kPa",
    val qFrac: Float = 0f,
    val stages: List<StageRow> = emptyList(),
    val chute: String = "none",
    val throttle: Float = 1f,
    val clock: String = "T+ 00:00",
    val warp: String = "",
    val status: String = "",
    val earnings: Int = 0,
    val autopilot: Boolean = false,
    val hold: Hold? = null,
    val map: Boolean = false,
    val paused: Boolean = false,
)

val WARPS = intArrayOf(1, 2, 4, 10, 50, 100, 500, 1000)

class FlightController(save: SaveData, private val sound: SoundEngine?, private val buzz: (Buzz) -> Unit) {
    val f = Flight(save.design, save)
    var layout: RocketLayout = layoutFor()
        private set
    private val baseH = max(layout.h, 8f)
    val cam = Camera()
    private var camScale = 0.0
    var zoom = 1.0
    var map = false
    var mapZoom = 1.0
    var mapPanX = 0.0
    var mapPanY = 0.0
    var mapScale = 1.0
        private set
    var warp = 0
    private val particles = ArrayList<Particle>()
    val newMilestones = ArrayList<String>()
    private var pred: Prediction? = null
    private var predAtMs = 0L
    var over = false
        private set
    var overKind: EndKind? = null
        private set
    private var overT = 0.0
    var paused = false
    private var lifted = false
    var touchInput = 0.0
    var keyLeft = false
    var keyRight = false
    var keyThrUp = false
    var keyThrDown = false
    var crashSpeed = 0.0
        private set
    var crashBody: BodyId = BodyId.PLANET
        private set
    var failQ = 0.0
        private set
    private var toastSeq = 0L
    private var clockMs = 0L
    private var hudAt = 0L

    val toasts = mutableStateListOf<Toast>()
    var hud by mutableStateOf(HudState())
        private set
    /** Bumped every frame so the canvas redraws. */
    var frame by mutableLongStateOf(0L)
        private set
    var summaryReady by mutableStateOf(false)
        private set

    private fun layoutFor() = layoutRocket(f.stages.map { LayoutStage(it.engine.id, it.tanks, it.fins) }, TopSpec(f.design.nose, f.chute.has))

    fun toast(text: String, kind: ToastKind = ToastKind.NORMAL) {
        toasts.add(Toast(toastSeq++, text, kind, clockMs))
        while (toasts.size > 4) toasts.removeAt(0)
    }

    fun act(a: Action) {
        if (over) return
        when (a) {
            Action.STAGE -> if (f.stage()) buzz(Buzz.TICK)
            Action.CHUTE -> when {
                !f.chute.has -> toast("No parachute fitted", ToastKind.BAD)
                f.deployChute() -> toast("Parachute armed")
            }
            Action.THR_UP -> f.throttle = min(1.0, ((f.throttle * 10).roundToInt() + 1) / 10.0)
            Action.THR_DOWN -> f.throttle = max(0.0, ((f.throttle * 10).roundToInt() - 1) / 10.0)
            Action.FULL -> f.throttle = 1.0
            Action.CUT -> f.throttle = 0.0
            Action.WARP_UP -> warp = min(WARPS.size - 1, warp + 1)
            Action.WARP_DOWN -> warp = max(0, warp - 1)
            Action.MAP -> { map = !map; mapZoom = 1.0; mapPanX = 0.0; mapPanY = 0.0 }
            Action.PRO, Action.RETRO -> {
                if (!f.autopilot) toast("Buy the Flight Computer in R&D", ToastKind.BAD)
                else {
                    val want = if (a == Action.PRO) Hold.PROGRADE else Hold.RETROGRADE
                    f.hold = if (f.hold == want) null else want
                }
            }
            Action.FREE -> f.hold = null
            Action.PAUSE -> paused = !paused
        }
        hud = buildHud()
    }

    fun setThrottle(v: Double) { f.throttle = v.coerceIn(0.0, 1.0) }

    fun zoomBy(k: Double) {
        if (map) mapZoom = (mapZoom * k).coerceIn(0.05, 5000.0) else zoom = (zoom * k).coerceIn(2e-6, 6.0)
    }

    fun pan(dxPx: Float, dyPx: Float) {
        if (!map) return
        mapPanX -= dxPx / mapScale; mapPanY += dyPx / mapScale
    }

    fun endManually() {
        if (over) return
        if (f.ended == null) f.ended = EndKind.ENDED
        endFlight(f.ended!!)
    }

    private fun maxWarpIndex(): Int {
        val alt = f.altitude()
        if (f.landedOn == BodyId.PLANET && !f.stats.airborne) return 0
        if (f.thrusting || alt < Planet.ATM) return 2
        return WARPS.size - 1
    }

    /** Advance one frame of real time. */
    fun tick(dtIn: Double) {
        val dt = min(0.05, dtIn)
        clockMs += (dt * 1000).toLong()
        if (!paused && !over) simulate(dt)
        for (p in particles) {
            p.age += dt; p.x += p.vx * dt; p.y += p.vy * dt; p.vx *= 0.985; p.vy *= 0.985; p.r += p.grow * dt
        }
        particles.removeAll { it.age >= it.life }
        updateCamera(dt)
        toasts.removeAll { clockMs - it.born > 3200 }
        if (over && !summaryReady) {
            overT += dt
            if (overT > if (overKind == EndKind.CRASH || overKind == EndKind.QFAIL) 2.2 else 0.8) summaryReady = true
        }
        if (clockMs - hudAt >= 100) { hudAt = clockMs; hud = buildHud() }
        val air = min(1.0, density(f.altitude()) / Planet.RHO0).toFloat()
        sound?.engine(if (f.thrusting && !paused && !over) f.throttle.toFloat() else 0f, air)
        frame++
    }

    private fun simulate(dt: Double) {
        var input = touchInput + (if (keyLeft) 1 else 0) - (if (keyRight) 1 else 0)
        input = input.coerceIn(-1.0, 1.0)
        if (input != 0.0 && f.hold != null) f.hold = null
        f.input = input
        if (keyThrUp) f.throttle = min(1.0, f.throttle + dt * 0.8)
        if (keyThrDown) f.throttle = max(0.0, f.throttle - dt * 0.8)

        val mw = maxWarpIndex()
        if (warp > mw) warp = mw
        val dom = f.dominant()
        val altD = dom.d - dom.body.r
        val vr = ((f.x - dom.cx) * (f.vx - dom.cvx) + (f.y - dom.cy) * (f.vy - dom.cvy)) / dom.d
        if (vr < 0 && f.landedOn == null) while (warp > 0 && altD / -vr < WARPS[warp] * 4) warp--

        var rem = dt * WARPS[warp]
        var n = 0
        while (rem > 1e-6 && n < 4000 && !f.dead && f.ended == null) {
            var h = 0.02
            val r = hypot(f.x, f.y)
            val s = f.stages.firstOrNull()
            val burning = f.ignited && f.throttle > 0 && s != null && s.fuel > 0
            if (!burning && f.landedOn == null && r - Planet.r > Planet.ATM) {
                val dm = hypot(f.x - f.moon.x(f.t), f.y - f.moon.y(f.t))
                h = (0.003 * min(sqrt(r.pow(3) / Planet.gm), sqrt(dm.pow(3) / Moon.gm))).coerceIn(0.02, 5.0)
            }
            h = min(h, rem)
            f.step(h)
            for (d in f.debris) f.stepDebris(d, h)
            rem -= h; n++
        }
        val it = f.debris.iterator()
        while (it.hasNext()) { val d = it.next(); if (d.gone) { if (d.crashed) explode(d.x, d.y, 0.5); it.remove() } }

        for (e in f.events) {
            when (e) {
                FlightEvent.Ignite -> { toast("Ignition!"); sound?.blip(440f) }
                is FlightEvent.Liftoff -> if (e.body == BodyId.MOON) toast("Liftoff from Luna!") else if (!lifted) { lifted = true; toast("Liftoff!") }
                FlightEvent.Flameout -> toast(if (f.stages.size > 1) "Burnout: press Stage to drop it" else "Out of fuel")
                is FlightEvent.Staged -> { layout = layoutFor(); toast(if (e.left > 0) "Stage separated" else "Pod free"); sound?.blip(660f) }
                FlightEvent.ChuteRip -> { toast("Parachute shredded: too fast!", ToastKind.BAD); sound?.blip(200f); buzz(Buzz.THUD) }
                is FlightEvent.Landed -> if (e.body == BodyId.MOON) { toast("Touchdown on Luna!", ToastKind.MILESTONE); sound?.blip(990f); buzz(Buzz.GOOD) }
                    else toast("Touchdown at %.1f m/s".format(e.speed))
                is FlightEvent.Crash -> { crashSpeed = e.speed; crashBody = e.body; explode(f.x, f.y, 1.0); buzz(Buzz.CRASH); endFlight(EndKind.CRASH) }
                FlightEvent.QFail -> { failQ = f.q; explode(f.x, f.y, 1.0); buzz(Buzz.CRASH); endFlight(EndKind.QFAIL) }
                FlightEvent.Lost -> endFlight(EndKind.LOST)
            }
        }
        f.events.clear()
        f.ended?.let { if (!over) endFlight(it) }
        checkMilestones()

        val rho = density(f.altitude())
        if (f.thrusting && warp < 3) {
            val big = rho > 0.01
            repeat(if (big) 2 else 1) {
                val dir = f.angle + PI + (Random.nextDouble() - 0.5) * 0.5
                val sp = 15 + Random.nextDouble() * 15
                particles += Particle(
                    f.x, f.y, cos(dir) * sp + if (big) 0.0 else f.vx, sin(dir) * sp + if (big) 0.0 else f.vy,
                    if (big) 1.6 else 0.6, if (big) 3.5 else 1.0, if (big) 5.0 else 0.6, if (big) 0.5f else 0.8f,
                    if (big) Color(0xFFE9EEF0) else Color(0xFFFFB35A),
                )
            }
        }
        if (particles.size > 500) particles.subList(0, particles.size - 500).clear()
    }

    private fun explode(x: Double, y: Double, size: Double) {
        sound?.boom(size.toFloat())
        val sp = 20 * size + 10
        val cols = listOf(Color(0xFFFFD34A), Color(0xFFFF8A3A), Color(0xFFFF5A36), Color(0xFF5D6670))
        repeat((70 * size + 10).toInt()) { k ->
            val a = Random.nextDouble() * 2 * PI
            val v = Random.nextDouble() * sp
            particles += Particle(x, y, cos(a) * v, sin(a) * v, 1 + Random.nextDouble() * 3 * size, 4 * size, 1 + Random.nextDouble() * 2.5, 0.9f, cols[k % 4])
        }
    }

    private fun checkMilestones() {
        for (m in Milestones.all) {
            if (m.id in newMilestones || m.id in alreadyDone) continue
            if (m.check(f.stats)) {
                newMilestones += m.id
                toast("${m.name}  +$${"%,d".format(m.reward)}", ToastKind.MILESTONE)
                sound?.blip(990f); buzz(Buzz.GOOD)
            }
        }
    }
    private val alreadyDone = save.milestones

    private fun endFlight(kind: EndKind) {
        if (over) return
        checkMilestones()
        over = true; overKind = kind; overT = 0.0; warp = 0
        sound?.engine(0f, 0f)
    }

    private fun updateCamera(dt: Double) {
        if (cam.h <= 1f) return // canvas not measured yet
        val d = f.dominant()
        val up = atan2(f.y - d.cy, f.x - d.cx)
        val rotT = up - PI / 2
        val diff = wrapAngle(rotT - cam.rot)
        cam.rot = if (abs(diff) > 0.5 && dt > 0) cam.rot + diff * min(1.0, dt * 2) else rotT
        var target = (cam.h * 0.16 / baseH) * zoom
        val altD = d.d - d.body.r
        val vrD = ((f.x - d.cx) * (f.vx - d.cvx) + (f.y - d.cy) * (f.vy - d.cvy)) / d.d
        if (f.landedOn == null && vrD < -1 && altD < 3000) target = min(target, cam.h * 0.35 / (altD + layout.h))
        if (camScale == 0.0) camScale = target
        camScale = exp(ln(camScale) + (ln(target) - ln(camScale)) * min(1.0, dt * 3))
        cam.scale = camScale
        val mid = layout.h * 0.4
        cam.x = f.x + cos(f.angle) * mid; cam.y = f.y + sin(f.angle) * mid
    }

    fun draw(scope: DrawScope, tm: TextMeasurer) = with(scope) {
        cam.w = size.width; cam.h = size.height
        if (map) {
            val now = clockMs
            if (pred == null || now - predAtMs > 150) { pred = predict(f); predAtMs = now }
            val mx = f.moon.x(f.t); val my = f.moon.y(f.t)
            val inMoon = hypot(f.x - mx, f.y - my) < Moon.soi
            val cx = if (inMoon) mx else 0.0
            val cy = if (inMoon) my else 0.0
            var ext = if (inMoon) Moon.r * 3 else Planet.r * 2.2
            ext = max(ext, hypot(f.x - cx, f.y - cy) * 1.25)
            if (!inMoon) {
                val el = elements(f.x, f.y, f.vx, f.vy, Planet.gm)
                if (el.e < 1 && el.apo.isFinite()) ext = max(ext, min(el.apo * 1.15, Moon.ORBIT * 1.3))
            }
            mapScale = min(size.width, size.height) / 2 / ext * mapZoom
            drawMap(f, pred, MapCam(cx + mapPanX, cy + mapPanY, mapScale), tm)
            return@with
        }
        drawSky(cam, f)
        drawBody(cam, Moon, f.moon.x(f.t), f.moon.y(f.t), false)
        drawBody(cam, Planet, 0.0, 0.0, true)
        drawPad(cam)
        drawParticles(cam, particles)
        for (db in f.debris) {
            val l = layoutRocket(listOf(LayoutStage(db.stage.engine.id, db.stage.tanks, db.stage.fins)), null)
            atRocket(cam, db.x, db.y, db.angle, l, 6f * density) { drawRocket(l) }
        }
        if (!f.dead) {
            val rho = (density(f.altitude()) / Planet.RHO0).toFloat()
            val pl = atRocket(cam, f.x, f.y, f.angle, layout, 26f * density) {
                drawRocket(layout, if (f.thrusting) f.throttle.toFloat() else 0f, rho, if (f.chute.active) f.chute.open.toFloat() else 0f)
            }
            val sp = hypot(f.vx, f.vy)
            if (rho > 0 && sp > 900 && f.q > 2000) {
                val a = (min(0.8, f.q / 30000) * min(1.0, (sp - 900) / 800)).toFloat()
                val rr = max(layout.h * pl.scale * 0.7f, 20f * density)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFAA5A).copy(alpha = a), Color(0x00FF5A36)), pl.center, rr), rr, pl.center)
            }
            if (pl.icon) drawIconRing(cam.toScreen(cam.x, cam.y))
        }
        drawClouds(cam)
    }

    private fun buildHud(): HudState {
        val d = f.dominant()
        val alt = d.d - d.body.r
        val rvx = f.vx - d.cvx; val rvy = f.vy - d.cvy
        val sp = hypot(rvx, rvy)
        val vr = ((f.x - d.cx) * rvx + (f.y - d.cy) * rvy) / d.d
        val el = elements(f.x - d.cx, f.y - d.cy, rvx, rvy, d.body.gm)
        val m = f.mass()
        val s = f.stages.firstOrNull()
        val gl = d.body.gm / (d.d * d.d)
        val twr = if (s != null && s.fuel > 0) s.engine.thrust * f.throttle / (m * gl) else 0.0
        var dvStage = 0.0; var dvTot = 0.0; var mm = m
        f.stages.forEachIndexed { i, st ->
            val dv = st.engine.ispVac * f.ispMult * G0 * ln(mm / (mm - st.fuel))
            if (i == 0) dvStage = dv
            dvTot += dv; mm -= st.dry + st.fuel
        }
        val landed = f.landedOn != null
        val rows = ArrayList<StageRow>()
        for (i in f.stages.indices.reversed()) {
            val st = f.stages[i]
            rows += StageRow("Stage ${f.dropped + i + 1}", st.engine.name, if (st.fuelMax > 0) (st.fuel / st.fuelMax).toFloat() else 0f, i == 0 && f.ignited)
        }
        val chute = when { !f.chute.has -> "none"; f.chute.broken -> "torn"; f.chute.deployed -> if (f.chute.open > 0) "open" else "armed"; else -> "ready" }
        val qf = min(1.0, f.qFrac).toFloat()
        val rocketAlt = f.altitude()
        val status = when {
            !f.ignited -> "Tap Stage to ignite"
            f.landedOn == BodyId.MOON -> "Landed on Luna. Throttle up to lift off."
            qf > 0.85f && !landed -> "Max Q! Throttle down"
            f.chute.has && !f.chute.deployed && vr < 0 && rocketAlt < 25000 && d.body === Planet && f.stats.maxAlt > 1000 -> "Falling: deploy the chute"
            s != null && s.fuel <= 0 && f.stages.size > 1 -> "Stage empty: press Stage"
            !f.thrusting && !landed && f.stats.reachedSpace && !f.stats.orbitFlight && d.body === Planet && el.peri < Planet.r + Planet.ATM && vr > 0 && rocketAlt > Planet.ATM ->
                "Burn sideways near apoapsis to raise periapsis"
            f.landedOn == BodyId.PLANET && f.ignited && !lifted && twr < 1 -> "Not enough thrust to lift off"
            else -> ""
        }
        val mw = maxWarpIndex()
        val warpText = when {
            paused -> "Paused"
            WARPS[warp] > 1 -> "Time ×${WARPS[warp]}"
            mw in 1 until WARPS.size - 1 -> "Warp up to ×${WARPS[mw]} here"
            else -> ""
        }
        val est = flightEarnings(f).total + newMilestones.sumOf { Milestones.byId(it).reward }
        return HudState(
            altLabel = if (d.body === Moon) "Altitude (Luna)" else "Altitude",
            alt = fmtDist(alt),
            speed = "%,d m/s".format(sp.roundToInt()),
            vertical = (if (vr >= 0) "+" else "") + "%,d m/s".format(vr.roundToInt()),
            apo = if (landed) "—" else if (el.energy < 0) fmtDist(el.apo - d.body.r) else "escape",
            peri = if (landed) "—" else if (el.peri < d.body.r) "Suborbital" else fmtDist(el.peri - d.body.r),
            dv = "${dvStage.roundToInt()} / ${dvTot.roundToInt()}",
            twr = "%.2f".format(twr),
            q = "%.1f / %d kPa".format(f.q / 1000, f.qLimit.roundToInt()),
            qFrac = qf,
            stages = rows,
            chute = chute,
            throttle = f.throttle.toFloat(),
            clock = fmtTime(f.t),
            warp = warpText,
            status = status,
            earnings = est,
            autopilot = f.autopilot,
            hold = f.hold,
            map = map,
            paused = paused,
        )
    }
}
