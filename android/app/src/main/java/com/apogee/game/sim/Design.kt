package com.apogee.game.sim

import kotlinx.serialization.Serializable

@Serializable
data class StageDesign(val engine: String = "popper", val tanks: List<String> = listOf("can"))

@Serializable
data class Design(
    val nose: String = "none",
    val fins: String = "basic",
    val chute: Boolean = false,
    val stages: List<StageDesign> = listOf(StageDesign("popper", listOf("can", "can"))),
) {
    companion object {
        val DEFAULT = Design()
    }
}

/** What the physics needs to know about progression. */
interface UpgradeSource {
    fun upgradeLevel(id: String): Int
}

fun UpgradeSource.upgradeValue(id: String): Double {
    val u = Upgrades.byId(id)
    return u.values[upgradeLevel(id).coerceIn(0, u.values.size - 1)]
}

object NoUpgrades : UpgradeSource {
    override fun upgradeLevel(id: String) = 0
}

class MapUpgrades(private val levels: Map<String, Int>) : UpgradeSource {
    override fun upgradeLevel(id: String) = levels[id] ?: 0
}
