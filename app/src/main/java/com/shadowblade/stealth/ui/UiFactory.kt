package com.shadowblade.stealth.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.shadowblade.stealth.core.AudioEngine

object UiFactory {
    const val BG_DARK = "#0F172A"
    const val PANEL_DARK = "#1E293B"
    const val PANEL_BORDER = "#475569"
    const val PRIMARY_GREEN = "#22C55E"
    const val PRIMARY_GREEN_DARK = "#15803D"
    const val GOLD = "#F59E0B"
    const val GOLD_LIGHT = "#FACC15"
    const val PURPLE = "#8B5CF6"
    const val DANGER = "#EF4444"
    const val SKY = "#38BDF8"
    const val TEXT_MUTED = "#94A3B8"

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun roundedBg(fillHex: String, strokeHex: String? = null, radiusDp: Float = 16f, strokeDp: Int = 2, ctx: Context): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * ctx.resources.displayMetrics.density
            setColor(Color.parseColor(fillHex))
            if (strokeHex != null) setStroke(dp(ctx, strokeDp), Color.parseColor(strokeHex))
        }
    }

    fun glossyBg(topHex: String, bottomHex: String, strokeHex: String, radiusDp: Float = 16f, strokeDp: Int = 2, ctx: Context): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor(topHex), Color.parseColor(bottomHex))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * ctx.resources.displayMetrics.density
            setStroke(dp(ctx, strokeDp), Color.parseColor(strokeHex))
        }
    }

    fun title(ctx: Context, text: String, sizeSp: Float = 26f, colorHex: String = "#FFFFFF"): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(colorHex))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 3f, Color.BLACK)
        }
    }

    fun label(ctx: Context, text: String, sizeSp: Float = 13f, colorHex: String = "#E2E8F0", bold: Boolean = false): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(colorHex))
            if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            setShadowLayer(3f, 0f, 2f, Color.argb(160, 0, 0, 0))
        }
    }

    fun button(
        ctx: Context,
        text: String,
        bgHex: String = PRIMARY_GREEN,
        strokeHex: String = PRIMARY_GREEN_DARK,
        textHex: String = "#FFFFFF",
        sizeSp: Float = 15f,
        padV: Int = 12,
        onClick: () -> Unit
    ): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(textHex))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedBg(bgHex, strokeHex, 14f, 2, ctx)
            setPadding(dp(ctx, 14), dp(ctx, padV), dp(ctx, 14), dp(ctx, padV))
            setShadowLayer(4f, 0f, 2f, Color.argb(180, 0, 0, 0))
            setOnClickListener {
                AudioEngine.play("click")
                onClick()
            }
        }
    }

    fun glossyButton(
        ctx: Context,
        text: String,
        topHex: String,
        bottomHex: String,
        strokeHex: String,
        textHex: String = "#FFFFFF",
        sizeSp: Float = 16f,
        padV: Int = 12,
        onClick: () -> Unit
    ): TextView {
        return TextView(ctx).apply {
            this.text = text
            textSize = sizeSp
            setTextColor(Color.parseColor(textHex))
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = glossyBg(topHex, bottomHex, strokeHex, 15f, 3, ctx)
            setPadding(dp(ctx, 14), dp(ctx, padV), dp(ctx, 14), dp(ctx, padV))
            setShadowLayer(5f, 0f, 3f, Color.argb(210, 0, 0, 0))
            setOnClickListener {
                AudioEngine.play("click")
                onClick()
            }
        }
    }

    fun card(ctx: Context, bgHex: String = PANEL_DARK, strokeHex: String = PANEL_BORDER, padDp: Int = 12): LinearLayout {
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(bgHex, strokeHex, 16f, 2, ctx)
            val p = dp(ctx, padDp)
            setPadding(p, p, p, p)
        }
    }

    fun spacer(ctx: Context, heightDp: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(ctx, heightDp))
    }

    fun hSpacer(ctx: Context, widthDp: Int): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ctx, widthDp), 1)
    }

    fun fmtCash(n: Int): String = when {
        n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000f)
        n >= 10_000 -> String.format("%.1fK", n / 1_000f)
        else -> "%,d".format(n)
    }
}
