package com.shadowblade.stealth.core

import android.content.Context
import org.json.JSONObject
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class EnemyDef(
    val id: String,
    val name: String,
    val tier: String,
    val sprite: String,
    val hp: Int,
    val speed: Float,
    val damage: Int,
    val fireRate: Float,
    val bulletSpeed: Float,
    val visionRange: Float,
    val visionAngle: Float,
    val attackRange: Float,
    val spread: Float,
    val pellets: Int,
    val weapon: String,
    val introLevel: Int,
    val cashMult: Float,
    val shieldFront: Boolean,
    val flamer: Boolean,
    val hacker: Boolean,
    val sniperLaser: Boolean,
    val stealthCloak: Boolean,
    val meleeRush: Boolean,
    val armorBackOnly: Int,
    val shieldRegen: Boolean
)

data class DogDef(
    val id: String,
    val name: String,
    val sprite: String,
    val hp: Int,
    val speed: Float,
    val smellRadius: Float,
    val barkRadius: Float,
    val damage: Int,
    val stationary: Boolean,
    val flees: Boolean,
    val introLevel: Int
)

data class AllyDef(
    val id: String,
    val name: String,
    val sprite: String,
    val desc: String,
    val cost: Int
)

data class WorldBossDef(
    val level: Int,
    val id: String,
    val name: String,
    val sprite: String,
    val hp: Int,
    val speed: Float,
    val damage: Int,
    val phases: Int,
    val enraged: Boolean,
    val gems: Int,
    val desc: String
)

data class MiniBossTier(val minLevel: Int, val maxLevel: Int, val pool: List<String>)

data class CharacterDef(
    val id: String,
    val name: String,
    val tab: String,
    val sprite: String,
    val bonusType: String, // standard, speed, health
    val bonusPct: Int,
    val priceCash: Int,
    val priceGems: Int,
    val skill: String, // none, shadow_cloak, double_stab, dodge_roll, smoke_bomb
    val featured: Boolean,
    val auraColor: String
) {
    fun statLabel(): String = when (bonusType) {
        "speed" -> "+$bonusPct% Speed"
        "health" -> "+$bonusPct% Health"
        else -> "Standard"
    }
    fun skillLabel(): String = when (skill) {
        "shadow_cloak" -> "Shadow Cloak"
        "double_stab" -> "Double Stab"
        "dodge_roll" -> "Dodge Roll"
        "smoke_bomb" -> "Smoke Bomb"
        else -> ""
    }
}

data class UpgradeDef(
    val id: String,
    val name: String,
    val maxLevel: Int,
    val step: Int,
    val baseCost: Int,
    val growth: Double
) {
    fun costForNext(currentLevel: Int): Int =
        (baseCost * growth.pow(currentLevel.toDouble())).roundToInt()
}

data class DailyRewardDef(val day: Int, val cash: Int, val gems: Int, val label: String)
data class MissionDef(val id: String, val title: String, val target: Int, val rewardCash: Int, val rewardGems: Int)
data class AchievementDef(val id: String, val title: String, val desc: String, val type: String, val target: Int, val gems: Int)

data class ChestLootDef(val tier: String, val name: String, val sprite: String, val cashMin: Int, val cashMax: Int, val gemsMin: Int, val gemsMax: Int)

data class WorldDef(
    val id: Int,
    val name: String,
    val minLevel: Int,
    val maxLevel: Int,
    val tileset: String,
    val card: String,
    val floorTile: String,
    val altTile: String,
    val wallColor: String,
    val accent: String
)

data class DifficultyFormulas(
    val totalLevels: Int,
    val bossInterval: Int,
    val finalBossLevel: Int,
    val baseEnemies: Int,
    val enemyDivisor: Int,
    val minEnemies: Int,
    val maxEnemies: Int,
    val fireRatePerLvl: Float,
    val fireRateCap: Float,
    val speedPerLvl: Float,
    val speedCap: Float,
    val visionPerLvl: Float,
    val visionCap: Float,
    val breatherEnemyMult: Float
)

object GameData {
    val enemies = LinkedHashMap<String, EnemyDef>()
    val dogs = LinkedHashMap<String, DogDef>()
    val allies = LinkedHashMap<String, AllyDef>()
    val worldBosses = LinkedHashMap<Int, WorldBossDef>()
    val miniBossTiers = ArrayList<MiniBossTier>()
    val characters = ArrayList<CharacterDef>()
    val upgrades = LinkedHashMap<String, UpgradeDef>()
    val dailyRewards = ArrayList<DailyRewardDef>()
    val dailyMissions = ArrayList<MissionDef>()
    val achievements = ArrayList<AchievementDef>()
    val chests = LinkedHashMap<String, ChestLootDef>()
    val worlds = ArrayList<WorldDef>()
    val tutorialTips = HashMap<Int, String>()
    val dropChances = HashMap<String, Float>()
    val strings = HashMap<String, String>()

    var randomUnlockCost = 5000
    var baseHp = 100
    var baseSpeed = 260f
    var baseKnifeRange = 90f
    var baseMagnetRange = 110f
    var hitInvulnS = 0.4f
    var stabDashS = 0.15f
    var stabRecoveryS = 0.25f
    var reviveGems = 20

    var formulas = DifficultyFormulas(200, 6, 200, 3, 8, 3, 20, 0.004f, 1.6f, 0.002f, 1.3f, 0.003f, 1.4f, 0.8f)

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val am = context.assets
        fun readJson(path: String): JSONObject =
            JSONObject(am.open(path).bufferedReader().use { it.readText() })

        // enemies.json
        val ej = readJson("data/enemies.json")
        val eObj = ej.getJSONObject("enemies")
        eObj.keys().forEach { id ->
            val o = eObj.getJSONObject(id)
            enemies[id] = EnemyDef(
                id, o.getString("name"), o.getString("tier"), o.getString("sprite"),
                o.getInt("hp"), o.getDouble("speed").toFloat(), o.getInt("damage"),
                o.getDouble("fire_rate").toFloat(), o.getDouble("bullet_speed").toFloat(),
                o.getDouble("vision_range").toFloat(), o.getDouble("vision_angle").toFloat(),
                o.getDouble("attack_range").toFloat(), o.getDouble("spread").toFloat(),
                o.getInt("pellets"), o.getString("weapon"), o.getInt("intro_level"),
                o.getDouble("cash_mult").toFloat(), o.getBoolean("shield_front"),
                o.getBoolean("flamer"), o.getBoolean("hacker"), o.getBoolean("sniper_laser"),
                o.getBoolean("stealth_cloak"), o.getBoolean("melee_rush"),
                o.getInt("armor_back_only"), o.getBoolean("shield_regen")
            )
        }
        val dObj = ej.getJSONObject("dogs")
        dObj.keys().forEach { id ->
            val o = dObj.getJSONObject(id)
            dogs[id] = DogDef(
                id, o.getString("name"), o.getString("sprite"),
                o.getInt("hp"), o.getDouble("speed").toFloat(),
                o.getDouble("smell_radius").toFloat(), o.getDouble("bark_radius").toFloat(),
                o.getInt("damage"), o.getBoolean("stationary"), o.getBoolean("flees"), o.getInt("intro_level")
            )
        }
        val aObj = ej.getJSONObject("allies")
        aObj.keys().forEach { id ->
            val o = aObj.getJSONObject(id)
            allies[id] = AllyDef(id, o.getString("name"), o.getString("sprite"), o.getString("desc"), o.getInt("cost"))
        }

        // bosses.json
        val bj = readJson("data/bosses.json")
        val mbArr = bj.getJSONArray("miniboss_tiers")
        for (i in 0 until mbArr.length()) {
            val o = mbArr.getJSONObject(i)
            val pArr = o.getJSONArray("pool")
            val pool = (0 until pArr.length()).map { pArr.getString(it) }
            miniBossTiers.add(MiniBossTier(o.getInt("min_level"), o.getInt("max_level"), pool))
        }
        val wbObj = bj.getJSONObject("world_bosses")
        wbObj.keys().forEach { k ->
            val lvl = k.toInt()
            val o = wbObj.getJSONObject(k)
            worldBosses[lvl] = WorldBossDef(
                lvl, o.getString("id"), o.getString("name"), o.getString("sprite"),
                o.getInt("hp"), o.getDouble("speed").toFloat(), o.getInt("damage"),
                o.getInt("phases"), o.getBoolean("enraged"), o.getInt("gems"), o.getString("desc")
            )
        }

        // characters.json
        val cj = readJson("data/characters.json")
        randomUnlockCost = cj.getInt("random_unlock_cost")
        val cArr = cj.getJSONArray("characters")
        for (i in 0 until cArr.length()) {
            val o = cArr.getJSONObject(i)
            characters.add(CharacterDef(
                o.getString("id"), o.getString("name"), o.getString("tab"), o.getString("sprite"),
                o.getString("bonus_type"), o.getInt("bonus_pct"),
                o.getInt("price_cash"), o.getInt("price_gems"),
                o.getString("skill"), o.getBoolean("featured"), o.getString("aura")
            ))
        }

        // economy.json
        val ecj = readJson("data/economy.json")
        val pb = ecj.getJSONObject("player_base")
        baseHp = pb.getInt("hp")
        baseSpeed = pb.getDouble("speed").toFloat()
        baseKnifeRange = pb.getDouble("knife_range").toFloat()
        baseMagnetRange = pb.getDouble("magnet_range").toFloat()
        hitInvulnS = pb.getDouble("hit_invuln_s").toFloat()
        stabDashS = pb.getDouble("stab_dash_s").toFloat()
        stabRecoveryS = pb.getDouble("stab_recovery_s").toFloat()
        reviveGems = pb.getInt("revive_gems")

        val upObj = ecj.getJSONObject("upgrades")
        upObj.keys().forEach { id ->
            val o = upObj.getJSONObject(id)
            upgrades[id] = UpgradeDef(
                id, o.getString("name"), o.getInt("max_level"),
                o.getInt("step"), o.getInt("base_cost"), o.getDouble("growth")
            )
        }
        val drArr = ecj.getJSONArray("daily_rewards")
        for (i in 0 until drArr.length()) {
            val o = drArr.getJSONObject(i)
            dailyRewards.add(DailyRewardDef(o.getInt("day"), o.getInt("cash"), o.getInt("gems"), o.getString("label")))
        }
        val dmArr = ecj.getJSONArray("daily_missions")
        for (i in 0 until dmArr.length()) {
            val o = dmArr.getJSONObject(i)
            dailyMissions.add(MissionDef(o.getString("id"), o.getString("title"), o.getInt("target"), o.getInt("reward_cash"), o.getInt("reward_gems")))
        }
        val achArr = ecj.getJSONArray("achievements")
        for (i in 0 until achArr.length()) {
            val o = achArr.getJSONObject(i)
            achievements.add(AchievementDef(o.getString("id"), o.getString("title"), o.getString("desc"), o.getString("type"), o.getInt("target"), o.getInt("gems")))
        }

        // loot.json
        val lj = readJson("data/loot.json")
        val dcObj = lj.getJSONObject("drop_chances")
        dcObj.keys().forEach { k -> dropChances[k] = dcObj.getDouble(k).toFloat() }
        val chObj = lj.getJSONObject("chests")
        chObj.keys().forEach { tier ->
            val o = chObj.getJSONObject(tier)
            chests[tier] = ChestLootDef(tier, o.getString("name"), o.getString("sprite"), o.getInt("cash_min"), o.getInt("cash_max"), o.getInt("gems_min"), o.getInt("gems_max"))
        }

        // difficulty.json
        val dj = readJson("data/difficulty.json")
        val wArr = dj.getJSONArray("worlds")
        for (i in 0 until wArr.length()) {
            val o = wArr.getJSONObject(i)
            worlds.add(WorldDef(
                o.getInt("id"), o.getString("name"), o.getInt("min_level"), o.getInt("max_level"),
                o.getString("tileset"), o.getString("card"), o.getString("floor_tile"),
                o.getString("alt_tile"), o.getString("wall_color"), o.getString("accent")
            ))
        }
        val fo = dj.getJSONObject("formulas")
        formulas = DifficultyFormulas(
            dj.getInt("total_levels"), dj.getInt("boss_interval"), dj.getInt("final_boss_level"),
            fo.getInt("base_enemies"), fo.getInt("enemy_divisor"),
            fo.getInt("min_enemies"), fo.getInt("max_enemies"),
            fo.getDouble("fire_rate_per_lvl").toFloat(), fo.getDouble("fire_rate_cap").toFloat(),
            fo.getDouble("speed_per_lvl").toFloat(), fo.getDouble("speed_cap").toFloat(),
            fo.getDouble("vision_per_lvl").toFloat(), fo.getDouble("vision_cap").toFloat(),
            fo.getDouble("breather_enemy_mult").toFloat()
        )
        val tt = dj.getJSONObject("tutorial_tips")
        tt.keys().forEach { k -> tutorialTips[k.toInt()] = tt.getString(k) }

        // strings_en.json
        val sj = readJson("data/strings_en.json")
        sj.keys().forEach { k -> strings[k] = sj.getString(k) }

        loaded = true
    }

    fun isBossLevel(level: Int): Boolean =
        level in 1..formulas.totalLevels && (level % formulas.bossInterval == 0 || level == formulas.finalBossLevel)

    fun isWorldBossLevel(level: Int): Boolean = worldBosses.containsKey(level)

    fun worldForLevel(level: Int): WorldDef =
        worlds.firstOrNull { level in it.minLevel..it.maxLevel } ?: worlds.last()

    fun enemyFireRateMult(level: Int): Float =
        min(formulas.fireRateCap, 1f + formulas.fireRatePerLvl * level)

    fun enemySpeedMult(level: Int): Float =
        min(formulas.speedCap, 1f + formulas.speedPerLvl * level)

    fun enemyVisionMult(level: Int): Float =
        min(formulas.visionCap, 1f + formulas.visionPerLvl * level)

    fun enemyCountForLevel(level: Int): Int {
        // Ramp enemy count up as player approaches each boss level (posInCycle 1..5 -> +0..+4)
        // Always strictly between 6 and 15 enemies on every normal level.
        val posInCycle = level % formulas.bossInterval // 1..5 for normal levels
        val chapterBase = 6 + (level / 30).coerceAtMost(5)
        val ramp = (if (posInCycle == 0) 5 else posInCycle) - 1
        return (chapterBase + ramp).coerceIn(6, 15)
    }

    fun characterById(id: String): CharacterDef =
        characters.firstOrNull { it.id == id } ?: characters.first()
}
