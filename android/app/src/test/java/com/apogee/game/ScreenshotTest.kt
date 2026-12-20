package com.apogee.game

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.apogee.game.data.SaveData
import com.apogee.game.game.Action
import com.apogee.game.game.GameViewModel
import com.apogee.game.game.Screen
import com.apogee.game.sim.Design
import com.apogee.game.sim.Planet
import com.apogee.game.sim.StageDesign
import com.apogee.game.ui.AppRoot
import com.apogee.game.ui.ApogeeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Renders real app screens on the JVM (Robolectric native graphics) and saves PNGs under
 * app/screenshots/. Doubles as an end-to-end smoke test of the hangar → flight → summary loop.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private fun vm(save: SaveData? = null): GameViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("apogee", 0).edit().clear().commit()
        val vm = GameViewModel(app)
        vm.dismissTutorial()
        if (save != null) setSave(vm, save)
        return vm
    }

    private fun setSave(vm: GameViewModel, s: SaveData) {
        val f = GameViewModel::class.java.getDeclaredField("save\$delegate")
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        (f.get(vm) as androidx.compose.runtime.MutableState<SaveData>).value = s.validated()
    }

    private fun show(vm: GameViewModel) = rule.setContent { ApogeeTheme { AppRoot(vm) } }

    private fun frames(n: Int) { repeat(n) { rule.mainClock.advanceTimeBy(16) } }

    private val rich = SaveData(
        cash = 48_250,
        unlocked = setOf("engines.thumper", "engines.titan", "engines.whisper", "tanks.barrel", "tanks.silo", "noses.cone", "noses.ogive", "chute.chute", "fins.delta"),
        upg = mapOf("stages" to 2, "slots" to 2, "frame" to 2, "autopilot" to 1, "wheel" to 1),
        milestones = setOf("alt1k", "alt5k", "alt10k", "alt25k", "alt45k", "space"),
        design = Design("ogive", "delta", true, listOf(
            StageDesign("titan", listOf("silo", "silo", "silo")),
            StageDesign("thumper", listOf("barrel", "barrel")),
            StageDesign("whisper", listOf("barrel", "barrel")),
        )),
        seenTutorial = true,
    )

    @Test fun tutorial() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("apogee", 0).edit().clear().commit()
        show(GameViewModel(app))
        rule.onRoot().captureRoboImage("screenshots/01_tutorial.png")
    }

    @Test fun hangarStarter() {
        show(vm())
        rule.onRoot().captureRoboImage("screenshots/02_hangar.png")
    }

    @Test fun hangarBigRocket() {
        show(vm(rich))
        rule.onRoot().captureRoboImage("screenshots/03_hangar_big.png")
    }

    @Test fun rnd() {
        val v = vm(rich)
        show(v)
        rule.runOnIdle { v.show(Screen.RND) }
        rule.onRoot().captureRoboImage("screenshots/04_rnd.png")
    }

    @Test fun records() {
        val v = vm(rich)
        show(v)
        rule.runOnIdle { v.show(Screen.RECORDS) }
        rule.onRoot().captureRoboImage("screenshots/05_records.png")
    }

    @Test fun liftoffAndSummary() {
        val v = vm()
        show(v)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { v.startFlight() }
        frames(5)
        val fc = v.flight!!
        rule.runOnIdle { fc.act(Action.STAGE) }
        frames(180)
        assertTrue("rocket should be climbing", fc.f.altitude() > 20)
        rule.onRoot().captureRoboImage("screenshots/06_liftoff.png")
        rule.runOnIdle { fc.endManually() }
        frames(90)
        assertNotNull(v.summary)
        rule.onRoot().captureRoboImage("screenshots/07_summary.png")
        val before = v.save.records.flights
        assertEquals(1, before)
    }

    @Test fun orbitAndMap() {
        val v = vm(rich)
        show(v)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { v.startFlight() }
        frames(3)
        val f = v.flight!!.f
        rule.runOnIdle {
            val r = Planet.r + 100_000
            f.stage(); f.landedOn = null; f.stats.airborne = true; f.throttle = 0.0
            f.x = 0.0; f.y = r; f.vx = -sqrt(Planet.gm / r); f.vy = 0.0; f.angle = PI
        }
        frames(60)
        assertTrue(f.stats.orbited)
        rule.onRoot().captureRoboImage("screenshots/08_orbit.png")
        rule.runOnIdle {
            val r = Planet.r + 100_000
            val a = (r + 9e6) / 2
            f.x = 0.0; f.y = -r; f.vx = sqrt(Planet.gm * (2 / r - 1 / a)); f.vy = 0.0
            v.flight!!.act(Action.MAP)
        }
        frames(20)
        rule.onRoot().captureRoboImage("screenshots/09_map.png")
    }

    @Test fun moonDescent() {
        val v = vm(rich)
        show(v)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { v.startFlight() }
        frames(3)
        val f = v.flight!!.f
        rule.runOnIdle {
            f.stage(); f.landedOn = null; f.stats.airborne = true
            val mx = f.moon.x(f.t); val my = f.moon.y(f.t)
            val nx = mx / 9e6; val ny = my / 9e6
            f.x = mx - nx * (com.apogee.game.sim.Moon.r + 400); f.y = my - ny * (com.apogee.game.sim.Moon.r + 400)
            f.vx = f.moon.vx(f.t) + nx * 12; f.vy = f.moon.vy(f.t) + ny * 12
            f.angle = kotlin.math.atan2(-ny, -nx); f.throttle = 0.35
        }
        frames(40)
        rule.onRoot().captureRoboImage("screenshots/10_moon.png")
    }

    @Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.MediumTablet)
    @Test fun tabletHangar() {
        show(vm(rich))
        rule.onRoot().captureRoboImage("screenshots/11_tablet_hangar.png")
    }

    @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
    @Test fun landscapeFlight() {
        val v = vm(rich)
        show(v)
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { v.startFlight() }
        frames(3)
        rule.runOnIdle { v.flight!!.act(Action.STAGE) }
        frames(150)
        rule.onRoot().captureRoboImage("screenshots/12_landscape_flight.png")
    }
}
