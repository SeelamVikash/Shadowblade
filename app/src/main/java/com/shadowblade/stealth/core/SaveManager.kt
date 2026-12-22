package com.shadowblade.stealth.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SaveState(
    var version: Int = 2,
    var cash: Int = 600,
    var gems: Int = 40,
    var highestUnlocked: Int = 1,
    var selectedCharacter: String = "agent",
    var selectedAlly: String = "",
    var unlockedCharacters: MutableSet<String> = mutableSetOf("agent"),
    var unlockedAllies: MutableSet<String> = mutableSetOf(),
    var upgrades: MutableMap<String, Int> = mutableMapOf(
        "max_hp" to 0, "knife_range" to 0, "magnet_range" to 0, "starting_shield" to 0
    ),
    var levelStars: MutableMap<Int, Int> = mutableMapOf(),
    var totalKills: Int = 0,
    var totalChests: Int = 0,
    var totalIntel: Int = 0,
    var totalNoDamage: Int = 0,
    var totalBosses: Int = 0,
    var levelsSinceInterstitial: Int = 0,
    var claimedAchievements: MutableSet<String> = mutableSetOf(),
    var lastDailyDate: String = "",
    var dailyStreak: Int = 0,
    var missionDate: String = "",
    var missionProgress: MutableMap<String, Int> = mutableMapOf(),
    var missionClaimed: MutableSet<String> = mutableSetOf(),
    var soundEnabled: Boolean = true,
    var musicEnabled: Boolean = true,
    var hapticsEnabled: Boolean = true,
    var graphicsQuality: Int = 2, // 0 Low, 1 Med, 2 High
    var adsRemoved: Boolean = false
) {
    fun totalStars(): Int = levelStars.values.sum()
    fun effectiveMaxHp(): Int {
        val ch = GameData.characterById(selectedCharacter)
        val base = GameData.baseHp + (upgrades["max_hp"] ?: 0) * (GameData.upgrades["max_hp"]?.step ?: 15)
        return if (ch.bonusType == "health") (base * (1f + ch.bonusPct / 100f)).toInt() else base
    }
    fun effectiveSpeed(): Float {
        val ch = GameData.characterById(selectedCharacter)
        val base = GameData.baseSpeed
        return if (ch.bonusType == "speed") base * (1f + ch.bonusPct / 100f) else base
    }
    fun effectiveKnifeRange(): Float =
        GameData.baseKnifeRange + (upgrades["knife_range"] ?: 0) * (GameData.upgrades["knife_range"]?.step ?: 10)
    fun effectiveMagnetRange(): Float =
        GameData.baseMagnetRange + (upgrades["magnet_range"] ?: 0) * (GameData.upgrades["magnet_range"]?.step ?: 25)
    fun effectiveStartingShield(): Int =
        (upgrades["starting_shield"] ?: 0) * (GameData.upgrades["starting_shield"]?.step ?: 20)
}

object SaveManager {
    private const val FILE_NAME = "shadowblade_save.json"
    private const val CURRENT_VERSION = 2
    var state = SaveState()
        private set

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun load(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) {
            state = SaveState(missionDate = todayKey())
            return
        }
        try {
            val raw = file.readText()
            val j = JSONObject(raw)
            val s = SaveState()
            val ver = j.optInt("version", 1)
            s.version = CURRENT_VERSION
            s.cash = j.optInt("cash", 600)
            s.gems = j.optInt("gems", 40)
            s.highestUnlocked = j.optInt("highestUnlocked", 1).coerceIn(1, GameData.formulas.totalLevels)
            s.selectedCharacter = j.optString("selectedCharacter", "agent")
            s.selectedAlly = j.optString("selectedAlly", "")
            j.optJSONArray("unlockedCharacters")?.let { a ->
                s.unlockedCharacters.clear()
                for (i in 0 until a.length()) s.unlockedCharacters.add(a.getString(i))
            }
            if (s.unlockedCharacters.isEmpty()) s.unlockedCharacters.add("agent")
            j.optJSONArray("unlockedAllies")?.let { a ->
                s.unlockedAllies.clear()
                for (i in 0 until a.length()) s.unlockedAllies.add(a.getString(i))
            }
            j.optJSONObject("upgrades")?.let { o ->
                o.keys().forEach { k -> s.upgrades[k] = o.optInt(k, 0) }
            }
            j.optJSONObject("levelStars")?.let { o ->
                o.keys().forEach { k -> k.toIntOrNull()?.let { lvl -> s.levelStars[lvl] = o.optInt(k, 0) } }
            }
            s.totalKills = j.optInt("totalKills", 0)
            s.totalChests = j.optInt("totalChests", 0)
            s.totalIntel = j.optInt("totalIntel", 0)
            s.totalNoDamage = j.optInt("totalNoDamage", 0)
            s.totalBosses = j.optInt("totalBosses", 0)
            s.levelsSinceInterstitial = j.optInt("levelsSinceInterstitial", 0)
            j.optJSONArray("claimedAchievements")?.let { a ->
                for (i in 0 until a.length()) s.claimedAchievements.add(a.getString(i))
            }
            s.lastDailyDate = j.optString("lastDailyDate", "")
            s.dailyStreak = j.optInt("dailyStreak", 0)
            s.missionDate = j.optString("missionDate", todayKey())
            j.optJSONObject("missionProgress")?.let { o ->
                o.keys().forEach { k -> s.missionProgress[k] = o.optInt(k, 0) }
            }
            j.optJSONArray("missionClaimed")?.let { a ->
                for (i in 0 until a.length()) s.missionClaimed.add(a.getString(i))
            }
            s.soundEnabled = j.optBoolean("soundEnabled", true)
            s.musicEnabled = j.optBoolean("musicEnabled", true)
            s.hapticsEnabled = j.optBoolean("hapticsEnabled", true)
            s.graphicsQuality = j.optInt("graphicsQuality", 2).coerceIn(0, 2)
            s.adsRemoved = j.optBoolean("adsRemoved", false)

            // Migration v1 -> v2 safety check
            if (ver < 2 && s.selectedCharacter !in s.unlockedCharacters) {
                s.selectedCharacter = "agent"
            }
            state = s
            checkDailyReset()
        } catch (_: Exception) {
            state = SaveState(missionDate = todayKey())
        }
    }

    fun checkDailyReset() {
        val today = todayKey()
        if (state.missionDate != today) {
            state.missionDate = today
            state.missionProgress.clear()
            state.missionClaimed.clear()
        }
    }

    fun canClaimDaily(): Boolean = state.lastDailyDate != todayKey()

    fun claimDaily(context: Context): DailyRewardDef? {
        if (!canClaimDaily()) return null
        state.dailyStreak = (state.dailyStreak % GameData.dailyRewards.size) + 1
        val reward = GameData.dailyRewards.firstOrNull { it.day == state.dailyStreak } ?: GameData.dailyRewards.first()
        state.cash += reward.cash
        state.gems += reward.gems
        state.lastDailyDate = todayKey()
        save(context)
        return reward
    }

    fun recordMissionProgress(missionId: String, amount: Int = 1) {
        checkDailyReset()
        state.missionProgress[missionId] = (state.missionProgress[missionId] ?: 0) + amount
    }

    fun achievementValue(type: String): Int = when (type) {
        "kills" -> state.totalKills
        "level" -> state.highestUnlocked - 1
        "chests" -> state.totalChests
        "intel" -> state.totalIntel
        "stars" -> state.totalStars()
        "skins" -> state.unlockedCharacters.size
        "nodmg" -> state.totalNoDamage
        "bosses" -> state.totalBosses
        else -> 0
    }

    fun unclaimedAchievementsCount(): Int = GameData.achievements.count {
        it.id !in state.claimedAchievements && achievementValue(it.type) >= it.target
    }

    fun unclaimedMissionsCount(): Int {
        checkDailyReset()
        return GameData.dailyMissions.count {
            it.id !in state.missionClaimed && (state.missionProgress[it.id] ?: 0) >= it.target
        }
    }

    fun save(context: Context) {
        try {
            val s = state
            val j = JSONObject().apply {
                put("version", CURRENT_VERSION)
                put("cash", s.cash)
                put("gems", s.gems)
                put("highestUnlocked", s.highestUnlocked)
                put("selectedCharacter", s.selectedCharacter)
                put("selectedAlly", s.selectedAlly)
                put("unlockedCharacters", JSONArray(s.unlockedCharacters.toList()))
                put("unlockedAllies", JSONArray(s.unlockedAllies.toList()))
                put("upgrades", JSONObject().apply { s.upgrades.forEach { (k, v) -> put(k, v) } })
                put("levelStars", JSONObject().apply { s.levelStars.forEach { (k, v) -> put(k.toString(), v) } })
                put("totalKills", s.totalKills)
                put("totalChests", s.totalChests)
                put("totalIntel", s.totalIntel)
                put("totalNoDamage", s.totalNoDamage)
                put("totalBosses", s.totalBosses)
                put("levelsSinceInterstitial", s.levelsSinceInterstitial)
                put("claimedAchievements", JSONArray(s.claimedAchievements.toList()))
                put("lastDailyDate", s.lastDailyDate)
                put("dailyStreak", s.dailyStreak)
                put("missionDate", s.missionDate)
                put("missionProgress", JSONObject().apply { s.missionProgress.forEach { (k, v) -> put(k, v) } })
                put("missionClaimed", JSONArray(s.missionClaimed.toList()))
                put("soundEnabled", s.soundEnabled)
                put("musicEnabled", s.musicEnabled)
                put("hapticsEnabled", s.hapticsEnabled)
                put("graphicsQuality", s.graphicsQuality)
                put("adsRemoved", s.adsRemoved)
            }
            // Atomic write: tmp -> rename
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            val target = File(context.filesDir, FILE_NAME)
            tmp.writeText(j.toString())
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        } catch (_: Exception) {
        }
    }

    fun resetAll(context: Context) {
        state = SaveState(missionDate = todayKey())
        save(context)
    }
}
