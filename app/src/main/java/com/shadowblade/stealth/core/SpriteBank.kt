package com.shadowblade.stealth.core

import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

object SpriteBank {
    private val cache = HashMap<String, Bitmap>()
    private var assets: AssetManager? = null
    private val placeholderCache = HashMap<String, Bitmap>()

    fun init(context: Context) {
        assets = context.assets
    }

    fun get(key: String): Bitmap {
        cache[key]?.let { return it }
        val am = assets
        if (am != null) {
            try {
                val path = if (key.endsWith(".png")) "sprites/$key" else "sprites/$key.png"
                val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
                am.open(path).use { stream ->
                    val bmp = BitmapFactory.decodeStream(stream, null, opts)
                    if (bmp != null) {
                        cache[key] = bmp
                        return bmp
                    }
                }
            } catch (_: Exception) {
            }
        }
        return placeholder(key)
    }

    private fun placeholder(key: String): Bitmap {
        placeholderCache[key]?.let { return it }
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val hash = key.hashCode()
        p.color = Color.rgb(80 + (hash and 0x7F), 80 + ((hash shr 8) and 0x7F), 110 + ((hash shr 16) and 0x7F))
        c.drawRoundRect(RectF(8f, 8f, 88f, 88f), 16f, 16f, p)
        p.color = Color.WHITE
        p.textSize = 14f
        p.textAlign = Paint.Align.CENTER
        c.drawText(key.substringAfterLast("/").take(8), 48f, 52f, p)
        placeholderCache[key] = bmp
        return bmp
    }

    fun preloadCore() {
        listOf(
            "characters/agent", "enemies/bandit", "enemies/raider", "enemies/gangster",
            "tiles/concrete", "tiles/cracked", "tiles/diamond", "tiles/grate",
            "tiles/asphalt", "tiles/grass", "tiles/brick", "tiles/dirt", "tiles/sand",
            "pickups/cash", "pickups/gem", "pickups/health_orb", "pickups/speed_orb",
            "pickups/shield_orb", "pickups/damage_orb", "pickups/first_aid", "pickups/key", "pickups/intel",
            "props/crate_wooden", "props/crate_metal", "props/barrel_red", "props/bush_green",
            "props/door_glass", "props/door_iron", "props/door_sliding", "props/door_laser", "props/switch",
            "props/chest_treasure", "props/chest_rare", "props/chest_epic",
            "vfx/muzzle_flash", "vfx/blood", "vfx/explosion", "vfx/smoke"
        ).forEach { get(it) }
    }
}
