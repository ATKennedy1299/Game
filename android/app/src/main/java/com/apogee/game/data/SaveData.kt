package com.apogee.game.data

import android.content.Context
import com.apogee.game.sim.Category
import com.apogee.game.sim.Design
import com.apogee.game.sim.Parts
import com.apogee.game.sim.StageDesign
import com.apogee.game.sim.UpgradeSource
import com.apogee.game.sim.upgradeValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Serializable
data class Records(val maxAlt: Double = 0.0, val maxSpeed: Double = 0.0, val flights: Int = 0)

@Serializable
data class SaveData(
    val cash: Long = 0,
    val unlocked: Set<String> = emptySet(),
    val upg: Map<String, Int> = emptyMap(),
    val milestones: Set<String> = emptySet(),
    val records: Records = Records(),
    val design: Design = Design.DEFAULT,
    val muted: Boolean = false,
    val haptics: Boolean = true,
    val seenTutorial: Boolean = false,
) : UpgradeSource {
    override fun upgradeLevel(id: String) = upg[id] ?: 0

    fun owns(cat: Category, id: String): Boolean =
        Parts.cost(cat, id) == 0 || unlocked.contains(cat.key + "." + id)

    val maxStages get() = upgradeValue("stages").roundToInt()
    val tankSlots get() = upgradeValue("slots").roundToInt()

    /** Clamp the saved design to what is owned and allowed. */
    fun validated(): SaveData {
        val d = design
        if (d.stages.isEmpty()) return copy(design = Design.DEFAULT)
        val nose = if (owns(Category.NOSES, d.nose)) d.nose else "none"
        val fins = if (owns(Category.FINS, d.fins)) d.fins else "basic"
        val chute = d.chute && owns(Category.CHUTE, "chute")
        val stages = d.stages.take(maxStages).map { s ->
            StageDesign(
                if (owns(Category.ENGINES, s.engine)) s.engine else "popper",
                s.tanks.filter { owns(Category.TANKS, it) }.take(tankSlots),
            )
        }
        val nd = Design(nose, fins, chute, stages)
        return if (nd == d) this else copy(design = nd)
    }
}

class SaveRepository(context: Context) {
    private val prefs = context.getSharedPreferences("apogee", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): SaveData = try {
        prefs.getString(KEY, null)?.let { json.decodeFromString(SaveData.serializer(), it) }?.validated() ?: SaveData()
    } catch (e: Exception) {
        SaveData()
    }

    fun store(save: SaveData) {
        prefs.edit().putString(KEY, json.encodeToString(SaveData.serializer(), save)).apply()
    }

    companion object { private const val KEY = "save.v1" }
}
