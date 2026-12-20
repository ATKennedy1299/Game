package com.apogee.game

import com.apogee.game.sim.Design
import com.apogee.game.sim.EndKind
import com.apogee.game.sim.Flight
import com.apogee.game.sim.MapUpgrades
import com.apogee.game.sim.Milestones
import com.apogee.game.sim.Moon
import com.apogee.game.sim.Planet
import com.apogee.game.sim.StageDesign
import com.apogee.game.sim.designStats
import com.apogee.game.sim.elements
import com.apogee.game.sim.flightEarnings
import com.apogee.game.sim.predict
import com.apogee.game.sim.wrapAngle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/** Mirrors the balancing runs done against the web build (sim.js) so both versions play the same. */
class PhysicsTest {

    private data class Result(val maxAlt: Double, val dead: Boolean, val orbited: Boolean)

    private fun fly(design: Design, upg: Map<String, Int> = emptyMap(), turnAlt: Double? = null): Result {
        val f = Flight(design, MapUpgrades(upg), moonPhase = 2.0)
        f.stage()
        var t = 0.0
        val h = 0.02
        while (t < 4000 && !f.dead && f.ended == null) {
            val alt = f.altitude()
            if (f.qFrac > 0.8) f.throttle = max(0.2, f.throttle - 0.02) else if (f.throttle < 1) f.throttle = min(1.0, f.throttle + 0.01)
            if (turnAlt != null) {
                val up = atan2(f.y, f.x)
                val pitch = if (alt < 1000) 90.0 else max(0.0, 90 - 90 * ((alt - 1000) / turnAlt).pow(0.6))
                val target = up - (90 - pitch) * PI / 180
                f.input = (wrapAngle(target - f.angle) * 4 - f.omega * 2).coerceIn(-1.0, 1.0)
                val el = elements(f.x, f.y, f.vx, f.vy, Planet.gm)
                if (alt > 1000 && el.apo - Planet.r > 90000 && alt < 70000) f.throttle = 0.0
                if (alt > 70000 && el.peri - Planet.r < 75000) {
                    f.throttle = 1.0
                    val pro = atan2(f.vy, f.vx)
                    f.input = (wrapAngle(pro - f.angle) * 4 - f.omega * 2).coerceIn(-1.0, 1.0)
                    if (kotlin.math.abs(alt - (el.apo - Planet.r)) > 8000) f.throttle = 0.0
                }
                if (alt > 70000 && el.peri - Planet.r > 75000) f.throttle = 0.0
            }
            val s = f.stages.firstOrNull()
            if (s != null && s.fuel <= 0 && f.stages.size > 1) f.stage()
            f.step(h)
            f.debris.forEach { f.stepDebris(it, h) }
            f.events.clear()
            t += h
            if (f.stats.orbited) break
            if (!f.thrusting && t > 10 && turnAlt == null && f.vy < 0) break
        }
        return Result(f.stats.maxAlt, f.dead, f.stats.orbited)
    }

    private fun d(vararg stages: StageDesign, nose: String = "none") = Design(nose, "basic", false, stages.toList())

    @Test fun starterReachesAboutThirteenKm() {
        val r = fly(d(StageDesign("popper", listOf("can", "can"))))
        assertEquals(13.2, r.maxAlt / 1000, 1.0)
        assertFalse(r.dead)
    }

    @Test fun noseConeHelps() {
        val bare = fly(d(StageDesign("popper", listOf("can", "can"))))
        val cone = fly(d(StageDesign("popper", listOf("can", "can")), nose = "cone"))
        assertTrue(cone.maxAlt > bare.maxAlt)
    }

    @Test fun thumperReachesSpace() {
        val r = fly(d(StageDesign("thumper", listOf("barrel", "barrel", "barrel")), nose = "cone"), mapOf("slots" to 1, "frame" to 1))
        assertTrue("got ${r.maxAlt}", r.maxAlt > 150_000)
    }

    @Test fun twoStageRocketMakesOrbit() {
        val r = fly(
            d(StageDesign("thumper", List(4) { "barrel" }), StageDesign("whisper", listOf("barrel", "barrel")), nose = "cone"),
            mapOf("slots" to 2, "stages" to 1, "frame" to 1), turnAlt = 45000.0,
        )
        assertTrue(r.orbited)
    }

    @Test fun fullThrottleThumperBreaksWeakFrame() {
        // A hot rocket with no throttle management exceeds 30 kPa.
        val f = Flight(d(StageDesign("thumper", listOf("can", "can")), nose = "ogive"), MapUpgrades(mapOf()), 0.0)
        f.stage()
        var t = 0.0
        while (t < 120 && !f.dead) { f.step(0.02); t += 0.02 }
        assertTrue(f.dead)
    }

    @Test fun circularOrbitIsStableUnderLargeSteps() {
        val f = Flight(Design.DEFAULT, MapUpgrades(mapOf()), moonPhase = PI)
        val r = Planet.r + 100_000
        f.landedOn = null; f.ignited = true; f.throttle = 0.0
        f.x = 0.0; f.y = r; f.vx = -sqrt(Planet.gm / r); f.vy = 0.0
        repeat(20_000) { f.step(1.0) }
        val el = elements(f.x, f.y, f.vx, f.vy, Planet.gm)
        assertEquals(100_000.0, el.peri - Planet.r, 3000.0)
        assertEquals(100_000.0, el.apo - Planet.r, 3000.0)
        assertTrue(f.stats.orbited)
    }

    @Test fun parachuteLandsGentlyAndRecovers() {
        val f = Flight(Design(chute = true), MapUpgrades(mapOf()))
        f.stage(); f.stage() // ignite, then drop the only stage
        f.landedOn = null; f.stats.airborne = true
        f.x = 0.0; f.y = Planet.r + 3000; f.vx = 0.0; f.vy = -60.0
        f.deployChute()
        var t = 0.0
        while (t < 2000 && f.ended == null && !f.dead) { f.step(0.02); t += 0.02 }
        assertFalse(f.dead)
        assertEquals(EndKind.RECOVERED, f.ended)
        assertTrue(f.stats.landedHome)
        assertTrue(flightEarnings(f).recovered)
    }

    @Test fun moonLandingIsDetected() {
        val f = Flight(Design.DEFAULT, MapUpgrades(mapOf()), moonPhase = 0.0)
        f.landedOn = null; f.stats.airborne = true
        f.x = f.moon.x(0.0); f.y = f.moon.y(0.0) + Moon.r + 2
        f.vx = f.moon.vx(0.0); f.vy = f.moon.vy(0.0) - 3
        repeat(200) { f.step(0.02) }
        assertEquals(com.apogee.game.sim.BodyId.MOON, f.landedOn)
        assertTrue(Milestones.byId("mland").check(f.stats))
        // stays put on the moving moon
        repeat(500) { f.step(0.02) }
        val dist = hypot(f.x - f.moon.x(f.t), f.y - f.moon.y(f.t))
        assertEquals(Moon.r, dist, 1.0)
    }

    @Test fun predictionFindsImpactForSuborbitalHop() {
        val f = Flight(Design.DEFAULT, MapUpgrades(mapOf()))
        f.landedOn = null
        f.x = 0.0; f.y = Planet.r + 50_000; f.vx = 800.0; f.vy = 500.0
        val p = predict(f)
        assertNotNull(p.impact)
        assertTrue(p.count > 10)
    }

    @Test fun statsMatchWebBuild() {
        val st = designStats(d(StageDesign("popper", listOf("can", "can"))), MapUpgrades(mapOf()))
        assertEquals(1378.0, st.dvVac, 2.0)
        assertEquals(1.75, st.mass, 0.001)
    }
}
