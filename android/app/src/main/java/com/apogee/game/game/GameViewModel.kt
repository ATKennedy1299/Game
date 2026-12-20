package com.apogee.game.game

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.apogee.game.audio.SoundEngine
import com.apogee.game.data.SaveData
import com.apogee.game.data.SaveRepository
import com.apogee.game.render.fmtDist
import com.apogee.game.sim.CRASH_SPEED
import com.apogee.game.sim.Category
import com.apogee.game.sim.Design
import com.apogee.game.sim.Earnings
import com.apogee.game.sim.EndKind
import com.apogee.game.sim.Milestone
import com.apogee.game.sim.Milestones
import com.apogee.game.sim.Parts
import com.apogee.game.sim.StageDesign
import com.apogee.game.sim.Upgrades
import com.apogee.game.sim.designStats
import com.apogee.game.sim.flightEarnings
import com.apogee.game.sim.BodyId
import kotlin.math.max
import kotlin.math.roundToInt

enum class Screen { HANGAR, RND, RECORDS, FLIGHT }

data class Summary(
    val title: String, val good: Boolean, val why: String,
    val maxAlt: Double, val maxSpeed: Double, val time: Double,
    val earnings: Earnings, val milestones: List<Milestone>, val total: Long, val affordable: Int,
)

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = SaveRepository(app)
    var save by mutableStateOf(repo.load())
        private set
    var screen by mutableStateOf(Screen.HANGAR)
        private set
    var flight by mutableStateOf<FlightController?>(null)
        private set
    var summary by mutableStateOf<Summary?>(null)
        private set
    var launchBlocked by mutableStateOf(false)

    val sound = SoundEngine().also { it.muted = save.muted }
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
        (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    else @Suppress("DEPRECATION") (app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)

    private fun update(block: (SaveData) -> SaveData) {
        save = block(save).validated()
        repo.store(save)
    }

    fun show(s: Screen) { if (s != Screen.FLIGHT) screen = s }

    // ---------- hangar editing ----------
    private fun editDesign(block: (Design) -> Design) = update { it.copy(design = block(it.design)) }
    private fun editStage(i: Int, block: (StageDesign) -> StageDesign) =
        editDesign { d -> d.copy(stages = d.stages.mapIndexed { j, s -> if (j == i) block(s) else s }) }

    fun setNose(id: String) = editDesign { it.copy(nose = id) }
    fun setFins(id: String) = editDesign { it.copy(fins = id) }
    fun toggleChute() = editDesign { it.copy(chute = !it.chute) }
    fun setEngine(i: Int, id: String) = editStage(i) { it.copy(engine = id) }
    fun addTank(i: Int, id: String) = editStage(i) { if (it.tanks.size < save.tankSlots) it.copy(tanks = it.tanks + id) else it }
    fun removeTank(i: Int, j: Int) = editStage(i) { it.copy(tanks = it.tanks.filterIndexed { k, _ -> k != j }) }
    fun moveTank(i: Int, j: Int, dir: Int) = editStage(i) {
        val k = j + dir
        if (k !in it.tanks.indices) it else it.copy(tanks = it.tanks.toMutableList().apply { val t = this[j]; this[j] = this[k]; this[k] = t })
    }
    fun addStage() = editDesign { if (it.stages.size < save.maxStages) it.copy(stages = it.stages + StageDesign("popper", listOf("can"))) else it }
    fun removeStage(i: Int) = editDesign { if (it.stages.size > 1) it.copy(stages = it.stages.filterIndexed { j, _ -> j != i }) else it }
    fun resetDesign() = editDesign { Design.DEFAULT }

    // ---------- R&D ----------
    fun buyUpgrade(id: String) {
        val u = Upgrades.byId(id)
        val lvl = save.upgradeLevel(id)
        val cost = u.costs.getOrNull(lvl) ?: return
        if (save.cash < cost) return
        update { it.copy(cash = it.cash - cost, upg = it.upg + (id to lvl + 1)) }
        sound.blip(880f); buzz(Buzz.TICK)
    }

    fun buyPart(cat: Category, id: String) {
        val cost = Parts.cost(cat, id)
        if (save.owns(cat, id) || save.cash < cost) return
        update { it.copy(cash = it.cash - cost, unlocked = it.unlocked + (cat.key + "." + id)) }
        sound.blip(880f); buzz(Buzz.TICK)
    }

    fun affordableCount(s: SaveData = save): Int {
        var n = Upgrades.all.count { u -> u.costs.getOrNull(s.upgradeLevel(u.id))?.let { it <= s.cash } == true }
        n += Parts.engines.count { !s.owns(Category.ENGINES, it.id) && it.cost <= s.cash }
        n += Parts.tanks.count { !s.owns(Category.TANKS, it.id) && it.cost <= s.cash }
        n += Parts.noses.count { !s.owns(Category.NOSES, it.id) && it.cost <= s.cash }
        n += Parts.fins.count { !s.owns(Category.FINS, it.id) && it.cost <= s.cash }
        if (!s.owns(Category.CHUTE, "chute") && Parts.CHUTE_COST <= s.cash) n++
        return n
    }

    // ---------- settings ----------
    fun toggleMute() { update { it.copy(muted = !it.muted) }; sound.muted = save.muted }
    fun toggleHaptics() = update { it.copy(haptics = !it.haptics) }
    fun dismissTutorial() = update { it.copy(seenTutorial = true) }
    fun eraseProgress() { save = SaveData(); repo.store(save); sound.muted = false }

    // ---------- flight ----------
    fun startFlight() {
        val st = designStats(save.design, save)
        if (st.stages[0].twr < 1) { launchBlocked = true; return }
        summary = null
        flight = FlightController(save, sound, ::buzz)
        screen = Screen.FLIGHT
    }

    /** Called once the flight controller reports its end screen is due. */
    fun finishFlight() {
        val fc = flight ?: return
        if (summary != null) return
        val f = fc.f
        val er = flightEarnings(f)
        val ms = fc.newMilestones.map { Milestones.byId(it) }
        val total = er.total.toLong() + ms.sumOf { it.reward }
        update {
            it.copy(
                cash = it.cash + total,
                milestones = it.milestones + ms.map { m -> m.id },
                records = it.records.copy(
                    flights = it.records.flights + 1,
                    maxAlt = max(it.records.maxAlt, f.stats.maxAlt),
                    maxSpeed = max(it.records.maxSpeed, f.stats.maxSpeed),
                ),
            )
        }
        val (title, good, why) = when (fc.overKind) {
            EndKind.CRASH -> if (fc.crashBody == BodyId.MOON)
                Triple("New crater on Luna", false, "Hit the surface at ${fc.crashSpeed.roundToInt()} m/s. Landings need under ${CRASH_SPEED.roundToInt()} m/s.")
            else Triple("Lithobraked", false, "Hit Terra at ${fc.crashSpeed.roundToInt()} m/s. A parachute brings the pod down at about 5 m/s.")
            EndKind.QFAIL -> Triple("Torn apart", false, "Air pressure hit ${(fc.failQ / 1000).roundToInt()} kPa; the frame holds ${f.qLimit.roundToInt()} kPa. Throttle down low in the atmosphere, or reinforce the frame in R&D.")
            EndKind.RECOVERED -> Triple("Recovered", true, "Gentle touchdown. Recovery bonus ×1.25 on flight pay.")
            EndKind.LOST -> Triple("Gone interstellar", true, "Escaped the Terra system entirely.")
            else -> Triple("Flight complete", true, "Telemetry filed. Paid for everything you achieved.")
        }
        summary = Summary(title, good, why, f.stats.maxAlt, f.stats.maxSpeed, f.t, er, ms, total, affordableCount())
    }

    fun closeFlight(to: Screen) {
        sound.engine(0f, 0f)
        flight = null
        summary = null
        screen = to
    }

    fun relaunch() { closeFlight(Screen.HANGAR); startFlight() }

    fun nextGoal(): Milestone? = Milestones.all.firstOrNull { it.id !in save.milestones }
    fun bestText(): String = if (save.records.maxAlt > 0) "Best " + fmtDist(save.records.maxAlt) else "First launch"

    fun buzz(kind: Buzz) {
        if (!save.haptics) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val (ms, amp) = when (kind) {
            Buzz.TICK -> 15L to 80
            Buzz.GOOD -> 30L to 140
            Buzz.THUD -> 60L to 200
            Buzz.CRASH -> 220L to 255
        }
        try { v.vibrate(VibrationEffect.createOneShot(ms, amp)) } catch (_: Exception) {}
    }

    fun onResume() = sound.start()
    fun onPause() { sound.stop(); flight?.paused = true }

    override fun onCleared() { sound.stop() }
}
