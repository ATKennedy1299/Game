package com.apogee.game.sim

import kotlin.math.PI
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

/**
 * 2D flight physics. The planet sits fixed at the origin; the moon follows a circular orbit.
 * Units: metres, seconds, tonnes, kN.
 */
const val G0 = 9.81
const val CRASH_SPEED = 10.0
private const val CHUTE_CDA = 500.0
private const val CHUTE_RIP_Q = 8000.0

enum class BodyId { PLANET, MOON }

open class Body(val id: BodyId, val name: String, val r: Double, val gm: Double)

object Planet : Body(BodyId.PLANET, "Terra", 600_000.0, 9.81 * 6e5 * 6e5) {
    const val ATM = 70_000.0
    const val H = 5600.0
    const val RHO0 = 1.225
}

object Moon : Body(BodyId.MOON, "Luna", 150_000.0, 1.62 * 1.5e5 * 1.5e5) {
    const val ORBIT = 9e6
    val w = sqrt(Planet.gm / ORBIT.pow(3))
    val soi = ORBIT * (gm / Planet.gm).pow(0.4)
}

fun wrapAngle(a: Double): Double {
    var x = (a + PI) % (2 * PI)
    if (x < 0) x += 2 * PI
    return x - PI
}

fun density(alt: Double): Double = if (alt >= Planet.ATM) 0.0 else Planet.RHO0 * exp(-max(alt, 0.0) / Planet.H)

/** Moon position/velocity for a given phase at time t. */
class MoonTrack(val phase: Double) {
    fun x(t: Double) = Moon.ORBIT * cos(phase + Moon.w * t)
    fun y(t: Double) = Moon.ORBIT * sin(phase + Moon.w * t)
    fun vx(t: Double) = -Moon.ORBIT * Moon.w * sin(phase + Moon.w * t)
    fun vy(t: Double) = Moon.ORBIT * Moon.w * cos(phase + Moon.w * t)

    /** Gravity in the planet frame, including the indirect term (the moon also pulls the planet). */
    fun gravity(x: Double, y: Double, t: Double, out: DoubleArray) {
        val r2 = x * x + y * y
        val r = sqrt(r2)
        val k = -Planet.gm / (r2 * r)
        var ax = k * x
        var ay = k * y
        val mx = x(t); val my = y(t)
        val dx = mx - x; val dy = my - y
        val d2 = dx * dx + dy * dy
        val d = sqrt(d2)
        val km = Moon.gm / (d2 * d)
        val ki = Moon.gm / Moon.ORBIT.pow(3)
        ax += km * dx - ki * mx
        ay += km * dy - ki * my
        out[0] = ax; out[1] = ay
    }
}

data class Elements(val energy: Double, val h: Double, val e: Double, val a: Double, val peri: Double, val apo: Double, val argp: Double)

fun elements(x: Double, y: Double, vx: Double, vy: Double, gm: Double): Elements {
    val r = hypot(x, y)
    val v2 = vx * vx + vy * vy
    val energy = v2 / 2 - gm / r
    val h = x * vy - y * vx
    val ex = (vy * h) / gm - x / r
    val ey = (-vx * h) / gm - y / r
    val e = hypot(ex, ey)
    val a = -gm / (2 * energy)
    val peri = if (e < 1) a * (1 - e) else (h * h / gm) / (1 + e)
    val apo = if (energy < 0) a * (1 + min(e, 1.0)) else Double.POSITIVE_INFINITY
    return Elements(energy, h, e, a, peri, apo, atan2(ey, ex))
}

class FlightStage(
    val engine: Engine,
    val tanks: List<String>,
    val fins: String,
    var fuel: Double,
    val fuelMax: Double,
    val dry: Double,
    val w: Double,
)

fun buildStages(design: Design, up: UpgradeSource): List<FlightStage> {
    val alloys = up.upgradeValue("alloys")
    return design.stages.mapIndexed { i, s ->
        val e = Parts.engine(s.engine)
        val tanks = s.tanks.map { Parts.tank(it) }
        val fuel = tanks.sumOf { it.fuel }
        val fins = if (i == 0) design.fins else "none"
        val dry = e.mass + tanks.sumOf { it.dry * alloys } + (if (i > 0) Parts.DECOUPLER_MASS else 0.0) + Parts.fin(fins).mass
        val w = (tanks.map { it.w } + e.w + 2.5).max()
        FlightStage(e, s.tanks, fins, fuel, fuel, dry, w)
    }
}

fun topMass(design: Design) = Parts.POD_MASS + Parts.nose(design.nose).mass + if (design.chute) Parts.CHUTE_MASS else 0.0

data class StageStats(val m0: Double, val m1: Double, val fuel: Double, val dvVac: Double, val dvAtm: Double, val twr: Double, val burn: Double)
data class DesignStats(val stages: List<StageStats>, val mass: Double, val dvVac: Double)

fun designStats(design: Design, up: UpgradeSource): DesignStats {
    val stages = buildStages(design, up)
    val isp = up.upgradeValue("tuning")
    val out = arrayOfNulls<StageStats>(stages.size)
    var above = topMass(design)
    for (i in stages.indices.reversed()) {
        val s = stages[i]
        val m0 = above + s.dry + s.fuel
        val m1 = m0 - s.fuel
        val ispV = s.engine.ispVac * isp
        val ispA = s.engine.ispAtm * isp
        out[i] = StageStats(
            m0, m1, s.fuel,
            ispV * G0 * ln(m0 / m1), ispA * G0 * ln(m0 / m1),
            s.engine.thrust / (m0 * G0), s.fuel / (s.engine.thrust / (ispA * G0)),
        )
        above = m0
    }
    val list = out.map { it!! }
    return DesignStats(list, above, list.sumOf { it.dvVac })
}

class FlightStats {
    var maxAlt = 0.0
    var maxSpeed = 0.0
    var reachedSpace = false
    var landedHome = false
    var orbited = false
    var highOrbit = false
    var minMoonAlt = Double.POSITIVE_INFINITY
    var moonOrbited = false
    var landedMoon = false
    var escaped = false
    var airborne = false
    var orbitFlight = false
}

sealed class FlightEvent {
    data object Ignite : FlightEvent()
    data class Liftoff(val body: BodyId) : FlightEvent()
    data object Flameout : FlightEvent()
    data class Staged(val left: Int) : FlightEvent()
    data object ChuteRip : FlightEvent()
    data class Landed(val body: BodyId, val speed: Double) : FlightEvent()
    data class Crash(val body: BodyId, val speed: Double) : FlightEvent()
    data object QFail : FlightEvent()
    data object Lost : FlightEvent()
}

enum class Hold { PROGRADE, RETROGRADE }
enum class EndKind { RECOVERED, ENDED, LOST, CRASH, QFAIL }

class Debris(
    var x: Double, var y: Double, var vx: Double, var vy: Double, var angle: Double, val omega: Double,
    val stage: FlightStage, val mass: Double,
) {
    var life = 0.0
    var gone = false
    var crashed = false
}

class Dominant(val body: Body, val cx: Double, val cy: Double, val cvx: Double, val cvy: Double, val d: Double)

class Chute(val has: Boolean) {
    var deployed = false
    var broken = false
    var open = 0.0
    val active get() = deployed && !broken
}

class Flight(val design: Design, up: UpgradeSource, moonPhase: Double = Random.nextDouble() * 2 * PI) {
    val moon = MoonTrack(moonPhase)
    var t = 0.0
    var x = 0.0
    var y = Planet.r
    var vx = 0.0
    var vy = 0.0
    var angle = PI / 2
    var omega = 0.0
    var throttle = 1.0
    var ignited = false
    var input = 0.0
    var hold: Hold? = null
    val stages: MutableList<FlightStage> = buildStages(design, up).toMutableList()
    val top = topMass(design)
    val noseCd = Parts.nose(design.nose).cd
    val area = PI * ((stages.maxOfOrNull { it.w } ?: 2.5).coerceAtLeast(2.5) / 2).pow(2)
    val chute = Chute(design.chute)
    val qLimit = up.upgradeValue("frame")
    val wheel = up.upgradeValue("wheel")
    val ispMult = up.upgradeValue("tuning")
    val autopilot = up.upgradeValue("autopilot") > 0
    var landedOn: BodyId? = BodyId.PLANET
    var landNx = 0.0
    var landNy = 1.0
    private var overQ = 0.0
    var q = 0.0
    var qFrac = 0.0
    var thrusting = false
    var dead = false
    var ended: EndKind? = null
    val events = ArrayList<FlightEvent>()
    val debris = ArrayList<Debris>()
    var dropped = 0
    val stats = FlightStats()
    private val tmp = DoubleArray(2)

    fun mass(): Double = top + stages.sumOf { it.dry + it.fuel }

    fun dominant(): Dominant {
        val mx = moon.x(t); val my = moon.y(t)
        val d = hypot(x - mx, y - my)
        return if (d < Moon.soi) Dominant(Moon, mx, my, moon.vx(t), moon.vy(t), d)
        else Dominant(Planet, 0.0, 0.0, 0.0, 0.0, hypot(x, y))
    }

    fun altitude() = hypot(x, y) - Planet.r

    fun step(h: Double) {
        if (dead || ended != null) return
        val t0 = t
        val m = mass()
        val r = hypot(x, y)
        val alt = r - Planet.r
        val rho = density(alt)
        val s = stages.firstOrNull()
        var ax = 0.0
        var ay = 0.0
        thrusting = false

        if (ignited && s != null && s.fuel > 0 && throttle > 0) {
            val p = min(rho / Planet.RHO0, 1.0)
            val isp = (s.engine.ispVac + (s.engine.ispAtm - s.engine.ispVac) * p) * ispMult
            val f = s.engine.thrust * throttle
            var burn = f / (isp * G0) * h
            var frac = 1.0
            if (burn >= s.fuel) { frac = s.fuel / burn; burn = s.fuel }
            s.fuel -= burn
            val acc = f / m * frac
            ax += cos(angle) * acc; ay += sin(angle) * acc
            thrusting = true
            if (s.fuel <= 1e-9) { s.fuel = 0.0; events += FlightEvent.Flameout }
        }

        // Aerodynamics
        val v = hypot(vx, vy)
        q = 0.5 * rho * v * v
        val va = atan2(vy, vx)
        val aoa = if (v > 1) wrapAngle(angle - va) else 0.0
        var cdA = 0.0
        if (rho > 0) {
            cdA = 0.2 * noseCd * (1 + 2 * sin(aoa).pow(2)) * area
            if (chute.active) {
                chute.open = min(1.0, chute.open + h / 2)
                cdA += CHUTE_CDA * chute.open * chute.open
                if (q > CHUTE_RIP_Q) { chute.broken = true; events += FlightEvent.ChuteRip }
            }
        }
        val lim = qLimit * 1000 * (if (stages.isNotEmpty()) 1 else 3)
        if (q > lim) {
            overQ += h
            if (overQ > 0.25) { dead = true; events += FlightEvent.QFail; return }
        } else overQ = 0.0
        qFrac = q / lim

        // Rotation
        if (landedOn == null) {
            val fins = Parts.fin(s?.fins ?: "none")
            val qn = min(q / 6000, 2.5)
            val sm = sqrt(max(m, 0.4))
            val auth = (wheel * 0.9 + fins.ctrl * qn * 0.7) / sm
            var inp = input
            val hd = hold
            if (hd != null && autopilot) {
                val d = dominant()
                val rvx = vx - d.cvx; val rvy = vy - d.cvy
                if (hypot(rvx, rvy) > 0.5) {
                    var target = atan2(rvy, rvx)
                    if (hd == Hold.RETROGRADE) target += PI
                    val err = wrapAngle(target - angle)
                    inp = (err * 4 - omega * 2.2).coerceIn(-1.0, 1.0)
                }
            }
            var alpha = if (inp != 0.0) inp * auth else (-omega * 6).coerceIn(-auth, auth)
            if (v > 5 && rho > 0) {
                alpha += -fins.stab * qn * 1.2 * sin(aoa) / sm
                if (chute.active) alpha += -4 * chute.open * sin(wrapAngle(angle - va - PI)) - omega * 2
            }
            omega = (omega + alpha * h).coerceIn(-1.5, 1.5)
            angle = wrapAngle(angle + omega * h)
        }

        // Resting on a surface
        val lo = landedOn
        if (lo != null) {
            val onMoon = lo == BodyId.MOON
            val body: Body = if (onMoon) Moon else Planet
            val t1 = t0 + h
            val cx = if (onMoon) moon.x(t1) else 0.0
            val cy = if (onMoon) moon.y(t1) else 0.0
            val g = body.gm / (body.r * body.r)
            if (ax * landNx + ay * landNy > g * 1.01) {
                landedOn = null
                events += FlightEvent.Liftoff(lo)
            } else {
                x = cx + landNx * body.r; y = cy + landNy * body.r
                vx = if (onMoon) moon.vx(t1) else 0.0
                vy = if (onMoon) moon.vy(t1) else 0.0
                omega = 0.0
                angle = atan2(landNy, landNx)
                t = t1
                return
            }
        }

        // Integrate (kick-drift-kick)
        moon.gravity(x, y, t0, tmp)
        vx += (tmp[0] + ax) * h / 2; vy += (tmp[1] + ay) * h / 2
        x += vx * h; y += vy * h
        moon.gravity(x, y, t0 + h, tmp)
        vx += (tmp[0] + ax) * h / 2; vy += (tmp[1] + ay) * h / 2
        if (cdA > 0) {
            val k = 0.5 * rho * cdA / (m * 1000)
            val sp = hypot(vx, vy)
            val fac = 1 / (1 + k * sp * h)
            vx *= fac; vy *= fac
        }
        t = t0 + h

        contact(Planet, 0.0, 0.0, 0.0, 0.0)
        if (!dead) contact(Moon, moon.x(t), moon.y(t), moon.vx(t), moon.vy(t))
        if (!dead) track()
    }

    private fun contact(body: Body, cx: Double, cy: Double, cvx: Double, cvy: Double) {
        val dx = x - cx; val dy = y - cy
        val d = hypot(dx, dy)
        if (d >= body.r) return
        val nx = dx / d; val ny = dy / d
        val sp = hypot(vx - cvx, vy - cvy)
        x = cx + nx * body.r; y = cy + ny * body.r
        if (sp < CRASH_SPEED) {
            landedOn = body.id; landNx = nx; landNy = ny; vx = cvx; vy = cvy; omega = 0.0
            events += FlightEvent.Landed(body.id, sp)
            if (body.id == BodyId.MOON) stats.landedMoon = true
            else if (stats.airborne) { stats.landedHome = true; ended = EndKind.RECOVERED }
        } else {
            dead = true
            events += FlightEvent.Crash(body.id, sp)
        }
    }

    private fun track() {
        val st = stats
        val r = hypot(x, y)
        val alt = r - Planet.r
        if (alt > 50) st.airborne = true
        if (alt > st.maxAlt) st.maxAlt = alt
        val sp = hypot(vx, vy)
        if (sp > st.maxSpeed) st.maxSpeed = sp
        if (alt > Planet.ATM) st.reachedSpace = true
        val mx = moon.x(t); val my = moon.y(t)
        val dm = hypot(x - mx, y - my)
        if (dm - Moon.r < st.minMoonAlt) st.minMoonAlt = dm - Moon.r
        if (dm < Moon.soi) {
            val el = elements(x - mx, y - my, vx - moon.vx(t), vy - moon.vy(t), Moon.gm)
            if (el.e < 1 && el.peri > Moon.r + 3000 && el.apo < Moon.soi) st.moonOrbited = true
        } else {
            val el = elements(x, y, vx, vy, Planet.gm)
            if (alt > Planet.ATM && el.e < 1 && el.peri > Planet.r + Planet.ATM) {
                st.orbited = true; st.orbitFlight = true
                if (el.apo > Planet.r + 1e6) st.highOrbit = true
            }
            if (el.energy > 0 && r > Moon.ORBIT * 1.3) st.escaped = true
        }
        if (r > Moon.ORBIT * 4) { ended = EndKind.LOST; events += FlightEvent.Lost }
    }

    /** Ignite on the pad; afterwards drop the bottom stage. */
    fun stage(): Boolean {
        if (!ignited) { ignited = true; events += FlightEvent.Ignite; return true }
        if (stages.isEmpty()) return false
        val s = stages.removeAt(0)
        dropped++
        val bx = -cos(angle) * 3; val by = -sin(angle) * 3
        debris += Debris(x, y, vx + bx, vy + by, angle, (Random.nextDouble() - 0.5) * 0.6, s, s.dry + s.fuel)
        events += FlightEvent.Staged(stages.size)
        return true
    }

    fun deployChute(): Boolean {
        if (!chute.has || chute.deployed) return false
        chute.deployed = true
        return true
    }

    fun stepDebris(d: Debris, h: Double) {
        d.life += h
        moon.gravity(d.x, d.y, t, tmp)
        d.vx += tmp[0] * h; d.vy += tmp[1] * h
        val r = hypot(d.x, d.y)
        val rho = density(r - Planet.r)
        if (rho > 0) {
            val sp = hypot(d.vx, d.vy)
            val k = 0.5 * rho * 4 / (max(d.mass, 0.2) * 1000)
            val fac = 1 / (1 + k * sp * h)
            d.vx *= fac; d.vy *= fac
        }
        d.x += d.vx * h; d.y += d.vy * h
        d.angle += d.omega * h
        if (r < Planet.r) { d.gone = true; d.crashed = true }
        if (d.life > 400) d.gone = true
    }
}

class Prediction(
    /** Flat list of (x, y, x - moonX, y - moonY) per point. */
    val pts: DoubleArray,
    val count: Int,
    val impact: BodyId?,
    val impactX: Double, val impactY: Double,
    val closestD: Double, val closestX: Double, val closestY: Double, val closestMx: Double, val closestMy: Double,
)

/** Gravity-only coast prediction from the flight's current state. */
fun predict(f: Flight, maxSteps: Int = 2500): Prediction {
    val pts = DoubleArray(maxSteps * 4)
    if (f.landedOn != null) return Prediction(pts, 0, null, 0.0, 0.0, Double.POSITIVE_INFINITY, 0.0, 0.0, 0.0, 0.0)
    var x = f.x; var y = f.y; var vx = f.vx; var vy = f.vy; var t = f.t
    val g = DoubleArray(2)
    var swept = 0.0
    var prev = atan2(y, x)
    var best = Double.POSITIVE_INFINITY
    var cx = 0.0; var cy = 0.0; var cmx = 0.0; var cmy = 0.0
    var impact: BodyId? = null
    var ix = 0.0; var iy = 0.0
    var n = 0
    val mt = f.moon
    for (i in 0 until maxSteps) {
        val r = hypot(x, y)
        val dm = hypot(x - mt.x(t), y - mt.y(t))
        val hp = 0.012 * sqrt(r.pow(3) / Planet.gm)
        val hm = 0.012 * sqrt(dm.pow(3) / Moon.gm)
        val h = min(hp, hm).coerceIn(0.5, 900.0)
        mt.gravity(x, y, t, g); vx += g[0] * h / 2; vy += g[1] * h / 2
        x += vx * h; y += vy * h; t += h
        mt.gravity(x, y, t, g); vx += g[0] * h / 2; vy += g[1] * h / 2
        val mx = mt.x(t); val my = mt.y(t)
        pts[n * 4] = x; pts[n * 4 + 1] = y; pts[n * 4 + 2] = x - mx; pts[n * 4 + 3] = y - my
        n++
        val d2 = hypot(x - mx, y - my)
        if (d2 < best) { best = d2; cx = x; cy = y; cmx = mx; cmy = my }
        if (hypot(x, y) < Planet.r) { impact = BodyId.PLANET; ix = x; iy = y; break }
        if (d2 < Moon.r) { impact = BodyId.MOON; ix = x; iy = y; break }
        val a = atan2(y, x)
        swept += wrapAngle(a - prev); prev = a
        if (kotlin.math.abs(swept) > PI * 2.02 && d2 > Moon.soi) break
        if (hypot(x, y) > Moon.ORBIT * 3) break
    }
    return Prediction(pts, n, impact, ix, iy, best, cx, cy, cmx, cmy)
}

data class Earnings(val alt: Int, val speed: Int, val bonus: Int, val recovered: Boolean, val total: Int)

fun flightEarnings(f: Flight): Earnings {
    val st = f.stats
    val a = st.maxAlt
    val alt = min(a, 1e5) / 30 + max(0.0, min(a, 2e6) - 1e5) / 300
    val speed = st.maxSpeed / 2
    var bonus = 0
    if (st.orbitFlight) bonus += 2500
    if (st.minMoonAlt < 1e6) bonus += 5000
    if (st.landedMoon) bonus += 20000
    var total = alt + speed + bonus
    val recovered = f.ended == EndKind.RECOVERED
    if (recovered) total *= 1.25
    return Earnings(alt.roundToInt(), speed.roundToInt(), bonus, recovered, total.roundToInt())
}
