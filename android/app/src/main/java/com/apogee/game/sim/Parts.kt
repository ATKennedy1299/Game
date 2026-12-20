package com.apogee.game.sim

import kotlin.math.roundToInt

/** Masses in tonnes, thrust in kN (kN / t = m/s²), lengths in metres. */
data class Engine(
    val id: String, val name: String, val mass: Double, val thrust: Double,
    val ispAtm: Double, val ispVac: Double, val w: Double, val bell: Double, val cost: Int, val blurb: String,
)

data class Tank(val id: String, val name: String, val dry: Double, val fuel: Double, val h: Double, val w: Double, val cost: Int)

data class Nose(val id: String, val name: String, val mass: Double, val cd: Double, val h: Double, val cost: Int)

data class Fins(val id: String, val name: String, val mass: Double, val stab: Double, val ctrl: Double, val cost: Int)

enum class Category(val key: String) { ENGINES("engines"), TANKS("tanks"), NOSES("noses"), FINS("fins"), CHUTE("chute") }

object Parts {
    val engines = listOf(
        Engine("popper", "Popper", 0.4, 30.0, 200.0, 230.0, 2.5, 1.4, 0, "Tiny, cheap, honest. Everyone starts here."),
        Engine("thumper", "Thumper", 1.0, 100.0, 250.0, 280.0, 2.5, 1.8, 1200, "A proper kick off the pad. Watch your max Q."),
        Engine("whisper", "Whisper", 0.35, 40.0, 110.0, 345.0, 2.5, 2.0, 4000, "Vacuum engine. Wheezes in air, sings in space."),
        Engine("titan", "Titan", 2.6, 480.0, 270.0, 300.0, 3.75, 2.6, 9000, "Heavy lifter for big first stages."),
        Engine("phoenix", "Phoenix", 1.4, 180.0, 160.0, 370.0, 2.5, 2.6, 20000, "Efficient upper-stage workhorse."),
        Engine("nova", "Nova", 6.0, 1400.0, 285.0, 315.0, 3.75, 3.2, 36000, "Shakes windows in the next county."),
    )
    val tanks = listOf(
        Tank("can", "Fuel Can", 0.1, 0.4, 1.6, 2.5, 0),
        Tank("barrel", "Barrel", 0.18, 1.0, 3.2, 2.5, 800),
        Tank("silo", "Silo", 0.45, 3.6, 4.2, 3.75, 4000),
        Tank("tower", "Tower", 1.1, 9.0, 9.0, 3.75, 15000),
    )
    val noses = listOf(
        Nose("none", "Bare pod", 0.0, 1.0, 0.0, 0),
        Nose("cone", "Nose Cone", 0.05, 0.65, 1.4, 200),
        Nose("ogive", "Ogive Fairing", 0.08, 0.45, 2.4, 2500),
    )
    val fins = listOf(
        Fins("none", "No fins", 0.0, 0.0, 0.0, 0),
        Fins("basic", "Basic Fins", 0.1, 1.0, 1.0, 0),
        Fins("delta", "Delta Wings", 0.2, 1.6, 2.2, 3000),
    )
    const val CHUTE_MASS = 0.1
    const val CHUTE_COST = 1500
    const val POD_MASS = 0.25
    const val DECOUPLER_MASS = 0.05

    fun engine(id: String) = engines.firstOrNull { it.id == id } ?: engines[0]
    fun tank(id: String) = tanks.firstOrNull { it.id == id } ?: tanks[0]
    fun nose(id: String) = noses.firstOrNull { it.id == id } ?: noses[0]
    fun fin(id: String) = fins.firstOrNull { it.id == id } ?: fins[0]

    fun cost(cat: Category, id: String): Int = when (cat) {
        Category.ENGINES -> engine(id).cost
        Category.TANKS -> tank(id).cost
        Category.NOSES -> nose(id).cost
        Category.FINS -> fin(id).cost
        Category.CHUTE -> CHUTE_COST
    }
}

data class Upgrade(
    val id: String, val name: String, val values: List<Double>, val costs: List<Int>,
    val blurb: String, val fmt: (Double) -> String,
)

object Upgrades {
    val all = listOf(
        Upgrade("stages", "Decouplers", listOf(1.0, 2.0, 3.0, 4.0), listOf(2500, 10000, 35000), "Stack stages and drop empty ones.") {
            val n = it.roundToInt(); "$n ${if (n == 1) "stage" else "stages"}"
        },
        Upgrade("slots", "Taller Stacks", listOf(2.0, 3.0, 4.0, 6.0, 8.0), listOf(600, 2500, 8000, 20000), "More tanks on each stage.") {
            "${it.roundToInt()} tanks per stage"
        },
        Upgrade("frame", "Reinforced Frame", listOf(30.0, 45.0, 70.0, 110.0, 180.0), listOf(1000, 4000, 12000, 30000), "Survive more air pressure at speed.") {
            "Max Q ${it.roundToInt()} kPa"
        },
        Upgrade("wheel", "Reaction Wheels", listOf(1.0, 1.7, 2.8, 4.5), listOf(800, 3500, 10000), "Steer harder, even in vacuum.") {
            "%.1f× turning".format(it)
        },
        Upgrade("alloys", "Lightweight Alloys", listOf(1.0, 0.85, 0.72, 0.6), listOf(3000, 11000, 26000), "Lighter empty tanks, more Δv.") {
            "${(it * 100).roundToInt()}% tank weight"
        },
        Upgrade("tuning", "Engine Tuning", listOf(1.0, 1.04, 1.08, 1.12), listOf(2000, 8000, 24000), "Squeeze more out of every kilo.") {
            "+${((it - 1) * 100).roundToInt()}% efficiency"
        },
        Upgrade("autopilot", "Flight Computer", listOf(0.0, 1.0), listOf(5000), "Pro and Retro buttons lock your heading.") {
            if (it > 0) "Hold prograde / retrograde" else "Manual only"
        },
    )

    fun byId(id: String) = all.first { it.id == id }
}

data class Milestone(val id: String, val name: String, val desc: String, val reward: Int, val check: (FlightStats) -> Boolean)

object Milestones {
    private const val KM = 1000.0
    val all = listOf(
        Milestone("alt1k", "Off the pad", "Reach 1 km", 200) { it.maxAlt >= 1 * KM },
        Milestone("alt5k", "Bird strike", "Reach 5 km", 300) { it.maxAlt >= 5 * KM },
        Milestone("alt10k", "Above the clouds", "Reach 10 km", 600) { it.maxAlt >= 10 * KM },
        Milestone("alt25k", "Thin air", "Reach 25 km", 1000) { it.maxAlt >= 25 * KM },
        Milestone("alt45k", "Edge of the sky", "Reach 45 km", 1500) { it.maxAlt >= 45 * KM },
        Milestone("space", "Space!", "Cross the 70 km line", 4000) { it.maxAlt >= 70 * KM },
        Milestone("alt150k", "Deep black", "Reach 150 km", 3000) { it.maxAlt >= 150 * KM },
        Milestone("return", "Back in one piece", "Land safely after visiting space", 6000) { it.reachedSpace && it.landedHome },
        Milestone("orbit", "Orbit", "Periapsis above 70 km", 15000) { it.orbited },
        Milestone("high", "High orbit", "Orbit with apoapsis over 1,000 km", 8000) { it.highOrbit },
        Milestone("flyby", "Lunar flyby", "Pass within 1,000 km of Luna", 15000) { it.minMoonAlt <= 1000 * KM },
        Milestone("skim", "Skim the Moon", "Pass within 50 km of Luna", 15000) { it.minMoonAlt <= 50 * KM },
        Milestone("lorbit", "Lunar orbit", "Get captured by Luna", 30000) { it.moonOrbited },
        Milestone("mland", "Moon landing", "Touch down on Luna gently", 80000) { it.landedMoon },
        Milestone("mhome", "Home from the Moon", "Land on Terra after landing on Luna", 120000) { it.landedMoon && it.landedHome },
        Milestone("escape", "Escape velocity", "Break free of Terra", 25000) { it.escaped },
    )

    fun byId(id: String) = all.first { it.id == id }
}
