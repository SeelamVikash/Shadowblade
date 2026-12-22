package com.shadowblade.stealth.game

import android.graphics.*
import com.shadowblade.stealth.core.GameData
import com.shadowblade.stealth.core.SaveManager
import com.shadowblade.stealth.core.SpriteBank
import kotlin.math.*
import kotlin.random.Random

class GameRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val conePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val conePath = Path()
    private val tmpRect = RectF()

    // Touch button hitboxes (screen pixels)
    val pauseBtn = RectF()
    val grenadeBtn = RectF()
    val skillBtn = RectF()
    val allyBtn = RectF()

    private data class BiomePalette(
        val floorA: Int, val floorB: Int, val grout: Int,
        val crateTop: Int, val crateMid: Int, val crateFront: Int, val crateRim: Int, val cratePlank: Int
    )

    private fun paletteForWorld(worldId: Int): BiomePalette = when (worldId) {
        1 -> BiomePalette( // Warehouse: warm bright stone + rich wooden crates (matches reference!)
            Color.parseColor("#CBD0D3"), Color.parseColor("#C1C7CB"), Color.parseColor("#B0B7BC"),
            Color.parseColor("#B57432"), Color.parseColor("#9C5D22"), Color.parseColor("#5C3110"),
            Color.parseColor("#47240A"), Color.parseColor("#7D4718")
        )
        2 -> BiomePalette( // Industrial Base: cool brushed slate + steel crates
            Color.parseColor("#B6C0C9"), Color.parseColor("#AAB5BF"), Color.parseColor("#94A1AD"),
            Color.parseColor("#5B6E82"), Color.parseColor("#47586B"), Color.parseColor("#2B3846"),
            Color.parseColor("#1D2731"), Color.parseColor("#3B4A5B")
        )
        3 -> BiomePalette( // City Street: crisp urban tile + concrete/wood barriers
            Color.parseColor("#9BA3AE"), Color.parseColor("#8F98A4"), Color.parseColor("#7B8491"),
            Color.parseColor("#8C6239"), Color.parseColor("#734E2B"), Color.parseColor("#452D17"),
            Color.parseColor("#301E0E"), Color.parseColor("#5C3C1E")
        )
        4 -> BiomePalette( // Park / Compound: sunlit stone + trimmed timber/hedge crates
            Color.parseColor("#C8D4B8"), Color.parseColor("#BCC9AA"), Color.parseColor("#A5B591"),
            Color.parseColor("#6D8A3F"), Color.parseColor("#577030"), Color.parseColor("#34451B"),
            Color.parseColor("#243112"), Color.parseColor("#465C25")
        )
        5 -> BiomePalette( // Jungle Ruins: warm mossy limestone + temple stone blocks
            Color.parseColor("#C2BCA8"), Color.parseColor("#B6AF9A"), Color.parseColor("#9E9680"),
            Color.parseColor("#807560"), Color.parseColor("#695F4D"), Color.parseColor("#423B2F"),
            Color.parseColor("#2E2920"), Color.parseColor("#544B3C")
        )
        else -> BiomePalette( // Desert Outpost: golden sand tile + bleached supply crates
            Color.parseColor("#DFCCA4"), Color.parseColor("#D5C096"), Color.parseColor("#C2AB7E"),
            Color.parseColor("#B87E3B"), Color.parseColor("#9E682B"), Color.parseColor("#633D15"),
            Color.parseColor("#4A2C0D"), Color.parseColor("#82521F")
        )
    }

    fun draw(canvas: Canvas, engine: GameEngine, w: Int, h: Int, topInset: Int, bottomInset: Int) {
        val lvl = engine.level
        val pal = paletteForWorld(lvl.world.id)
        canvas.drawColor(Color.parseColor("#111827"))

        // Fit arena width snugly across portrait screen (zero awkward side gaps!)
        val worldW = lvl.width * TILE_SIZE
        val worldH = lvl.height * TILE_SIZE
        val zoom = (w / ((lvl.width - 0.6f) * TILE_SIZE)).coerceIn(0.95f, 1.8f)

        val viewW = w / zoom
        val viewH = h / zoom
        val clampedCamX = if (worldW <= viewW) worldW * 0.5f else engine.camX.coerceIn(viewW * 0.5f, worldW - viewW * 0.5f)
        val clampedCamY = if (worldH <= viewH) worldH * 0.5f else engine.camY.coerceIn(viewH * 0.5f, worldH - viewH * 0.5f)

        val shakeX = if (engine.shakeMag > 0.2f) (Random.nextFloat() * 2f - 1f) * engine.shakeMag else 0f
        val shakeY = if (engine.shakeMag > 0.2f) (Random.nextFloat() * 2f - 1f) * engine.shakeMag else 0f

        canvas.save()
        canvas.translate(w * 0.5f + shakeX, h * 0.5f + shakeY)
        canvas.scale(zoom, zoom)
        canvas.translate(-clampedCamX, -clampedCamY)

        drawFloorAndShadows(canvas, lvl, pal, clampedCamX, clampedCamY, viewW, viewH)
        drawToxicPools(canvas, engine)
        drawTelegraphs(canvas, engine)
        drawVisionCones(canvas, engine)
        drawHazards(canvas, engine)
        drawDoorsAndSwitches(canvas, engine)
        drawCrateWalls3D(canvas, lvl, pal, clampedCamX, clampedCamY, viewW, viewH)
        drawProps(canvas, engine)
        drawChestsAndPickups(canvas, engine)
        drawCashNotes(canvas, engine)
        drawDeadBodies(canvas, engine)
        drawDogs(canvas, engine)
        drawEnemies(canvas, engine)
        if (!engine.demoMode) drawPlayer(canvas, engine)
        drawBushes(canvas, engine)
        drawSmokeCloud(canvas, engine)
        drawBullets(canvas, engine)
        drawVfx(canvas, engine)
        drawFloatingTexts(canvas, engine)

        canvas.restore()

        if (engine.demoMode) {
            // Cool atmospheric tint behind Main Menu (just like reference image #2!)
            paint.color = Color.argb(145, 18, 28, 52)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            return
        }

        if (engine.alarmFlash > 0.01f) {
            paint.color = Color.argb((engine.alarmFlash * 90).toInt(), 239, 68, 68)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 34f
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.style = Paint.Style.FILL
            paint.strokeWidth = 0f
        }

        drawHud(canvas, engine, w, h, topInset, bottomInset)
        drawJoystick(canvas, engine)
    }

    private fun drawFloorAndShadows(canvas: Canvas, lvl: GeneratedLevel, pal: BiomePalette, cx: Float, cy: Float, vw: Float, vh: Float) {
        val minTx = ((cx - vw * 0.6f) / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTx = ((cx + vw * 0.6f) / TILE_SIZE).toInt().coerceAtMost(lvl.width - 1)
        val minTy = ((cy - vh * 0.6f) / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTy = ((cy + vh * 0.6f) / TILE_SIZE).toInt().coerceAtMost(lvl.height - 1)

        // Warm subtle checkered / herringbone stone floor
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                val left = tx * TILE_SIZE
                val top = ty * TILE_SIZE
                paint.color = if ((tx + ty) % 2 == 0) pal.floorA else pal.floorB
                canvas.drawRect(left, top, left + TILE_SIZE + 0.5f, top + TILE_SIZE + 0.5f, paint)

                // Subtle herringbone / diagonal plank texture
                strokePaint.color = Color.argb(26, Color.red(pal.grout), Color.green(pal.grout), Color.blue(pal.grout))
                strokePaint.strokeWidth = 1.5f
                canvas.drawRect(left, top, left + TILE_SIZE, top + TILE_SIZE, strokePaint)
                if ((tx + ty) % 2 == 0) {
                    canvas.drawLine(left + 12f, top + 12f, left + TILE_SIZE - 12f, top + TILE_SIZE - 12f, strokePaint)
                } else {
                    canvas.drawLine(left + TILE_SIZE - 12f, top + 12f, left + 12f, top + TILE_SIZE - 12f, strokePaint)
                }
            }
        }

        // Soft cast drop shadows below and slightly right of every wall/crate block (gives huge 3D depth!)
        paint.color = Color.argb(58, 15, 23, 42)
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                if (lvl.grid[ty][tx] == 1) {
                    val left = tx * TILE_SIZE
                    val top = ty * TILE_SIZE
                    if (ty + 1 < lvl.height && lvl.grid[ty + 1][tx] == 0) {
                        canvas.drawRect(left + 6f, top + TILE_SIZE, left + TILE_SIZE + 12f, top + TILE_SIZE + 18f, paint)
                    }
                    if (tx + 1 < lvl.width && lvl.grid[ty][tx + 1] == 0) {
                        canvas.drawRect(left + TILE_SIZE, top + 10f, left + TILE_SIZE + 14f, top + TILE_SIZE + 14f, paint)
                    }
                }
            }
        }
    }

    private fun drawCrateWalls3D(canvas: Canvas, lvl: GeneratedLevel, pal: BiomePalette, cx: Float, cy: Float, vw: Float, vh: Float) {
        val minTx = ((cx - vw * 0.6f) / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTx = ((cx + vw * 0.6f) / TILE_SIZE).toInt().coerceAtMost(lvl.width - 1)
        val minTy = ((cy - vh * 0.6f) / TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTy = ((cy + vh * 0.6f) / TILE_SIZE).toInt().coerceAtMost(lvl.height - 1)

        val lip = 16f
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                if (lvl.grid[ty][tx] != 1) continue
                val left = tx * TILE_SIZE
                val top = ty * TILE_SIZE
                val right = left + TILE_SIZE
                val bottom = top + TILE_SIZE
                val isBorder = tx == 0 || ty == 0 || tx == lvl.width - 1 || ty == lvl.height - 1
                val hasOpenBelow = ty + 1 < lvl.height && lvl.grid[ty + 1][tx] == 0
                val variant = lvl.tileVariant[ty][tx]

                if (isBorder) {
                    // Sleek dark metallic perimeter wall (matches bottom steel barrier in reference!)
                    paint.color = Color.parseColor("#334155")
                    canvas.drawRect(left, top, right + 0.5f, bottom + 0.5f, paint)
                    paint.color = Color.parseColor("#475569")
                    canvas.drawRect(left + 2f, top + 2f, right - 2f, bottom - (if (hasOpenBelow) 14f else 2f), paint)
                    if (hasOpenBelow) {
                        paint.color = Color.parseColor("#1E293B")
                        canvas.drawRect(left, bottom - 14f, right + 0.5f, bottom + 0.5f, paint)
                    }
                    strokePaint.color = Color.parseColor("#0F172A")
                    strokePaint.strokeWidth = 2f
                    canvas.drawRect(left, top, right, bottom, strokePaint)
                } else {
                    // Rich 3D Wooden Crate / Tactical Cover Block!
                    val topH = if (hasOpenBelow) TILE_SIZE - lip else TILE_SIZE

                    // 3D front face (dark mahogany thickness)
                    if (hasOpenBelow) {
                        paint.color = pal.crateFront
                        canvas.drawRect(left, bottom - lip, right + 0.5f, bottom + 0.5f, paint)
                        strokePaint.color = pal.crateRim
                        strokePaint.strokeWidth = 2f
                        canvas.drawLine(left + 4f, bottom - lip * 0.5f, right - 4f, bottom - lip * 0.5f, strokePaint)
                    }

                    // Top crate surface
                    paint.color = if (variant % 2 == 0) pal.crateTop else pal.crateMid
                    canvas.drawRect(left, top, right + 0.5f, top + topH + 0.5f, paint)

                    // Inner recessed wood panel
                    paint.color = if (variant % 2 == 0) pal.crateMid else pal.crateTop
                    tmpRect.set(left + 8f, top + 8f, right - 8f, top + topH - 8f)
                    canvas.drawRoundRect(tmpRect, 4f, 4f, paint)

                    // Wood plank grooves & X-brace detail
                    strokePaint.color = pal.cratePlank
                    strokePaint.strokeWidth = 2.2f
                    when (variant) {
                        0 -> { // Vertical planks
                            canvas.drawLine(left + TILE_SIZE * 0.33f, top + 8f, left + TILE_SIZE * 0.33f, top + topH - 8f, strokePaint)
                            canvas.drawLine(left + TILE_SIZE * 0.66f, top + 8f, left + TILE_SIZE * 0.66f, top + topH - 8f, strokePaint)
                        }
                        1 -> { // Cross-braced crate
                            canvas.drawLine(left + 10f, top + 10f, right - 10f, top + topH - 10f, strokePaint)
                            canvas.drawLine(right - 10f, top + 10f, left + 10f, top + topH - 10f, strokePaint)
                        }
                        2 -> { // Horizontal planks
                            canvas.drawLine(left + 8f, top + topH * 0.35f, right - 8f, top + topH * 0.35f, strokePaint)
                            canvas.drawLine(left + 8f, top + topH * 0.68f, right - 8f, top + topH * 0.68f, strokePaint)
                        }
                        else -> { // Reinforced top panel with diagonal brace
                            canvas.drawLine(left + 10f, top + topH - 10f, right - 10f, top + 10f, strokePaint)
                        }
                    }

                    // Crisp dark outline & top highlight bevel
                    strokePaint.color = Color.argb(65, 255, 240, 210)
                    strokePaint.strokeWidth = 2f
                    canvas.drawLine(left + 2f, top + 2f, right - 2f, top + 2f, strokePaint)

                    strokePaint.color = pal.crateRim
                    strokePaint.strokeWidth = 2.6f
                    canvas.drawRect(left, top, right, bottom, strokePaint)
                }
            }
        }
    }

    private fun drawVisionCones(canvas: Canvas, engine: GameEngine) {
        val revealAll = engine.player.reconRevealTimer > 0f
        for (e in engine.level.enemies) {
            if (!e.alive || e.isWorldBoss || e.cachedConeCount < 3) continue
            conePath.reset()
            conePath.moveTo(e.cachedConePts[0], e.cachedConePts[1])
            for (i in 1 until e.cachedConeCount) {
                conePath.lineTo(e.cachedConePts[i * 2], e.cachedConePts[i * 2 + 1])
            }
            conePath.close()

            val range = (e.def.visionRange * e.visionMult * 0.92f).coerceAtLeast(80f)
            val (cCenter, cEdge) = when (e.state) {
                EnemyState.ALERT -> Color.argb(145, 239, 68, 68) to Color.argb(18, 239, 68, 68)
                EnemyState.SUSPICIOUS -> Color.argb(135, 250, 204, 21) to Color.argb(18, 250, 204, 21)
                EnemyState.SEARCH -> Color.argb(120, 251, 146, 60) to Color.argb(15, 251, 146, 60)
                else -> if (revealAll) Color.argb(130, 56, 189, 248) to Color.argb(16, 56, 189, 248)
                else Color.argb(150, 255, 253, 240) to Color.argb(18, 255, 253, 240)
            }
            // Soft realistic radial flashlight falloff (matches reference!)
            conePaint.shader = RadialGradient(e.x, e.y, range, cCenter, cEdge, Shader.TileMode.CLAMP)
            canvas.drawPath(conePath, conePaint)
            conePaint.shader = null

            if (e.sniperCharge > 0.05f) {
                strokePaint.color = Color.argb((170 + sin(e.sniperCharge * 40f) * 80).toInt(), 255, 30, 30)
                strokePaint.strokeWidth = 2.5f + e.sniperCharge * 4f
                canvas.drawLine(e.x, e.y, engine.player.x, engine.player.y, strokePaint)
            }
        }
        // Security camera cones
        for (h in engine.level.hazards) {
            if (h.type != HazardType.CAMERA || h.disabledTimer > 0f) continue
            val rad = Math.toRadians(h.angleDeg.toDouble())
            val half = Math.toRadians(22.0)
            val r = 240f
            conePath.reset()
            conePath.moveTo(h.x, h.y)
            conePath.lineTo(h.x + (cos(rad - half) * r).toFloat(), h.y + (sin(rad - half) * r).toFloat())
            conePath.lineTo(h.x + (cos(rad + half) * r).toFloat(), h.y + (sin(rad + half) * r).toFloat())
            conePath.close()
            conePaint.shader = RadialGradient(h.x, h.y, r, Color.argb(120, 248, 113, 113), Color.argb(10, 248, 113, 113), Shader.TileMode.CLAMP)
            canvas.drawPath(conePath, conePaint)
            conePaint.shader = null
        }
    }

    private fun drawToxicPools(canvas: Canvas, engine: GameEngine) {
        for (t in engine.toxicPools) {
            paint.color = Color.argb((130 * (t.life / 6.0f).coerceIn(0f, 1f)).toInt(), 132, 204, 22)
            canvas.drawCircle(t.x, t.y, t.radius, paint)
            strokePaint.color = Color.argb(150, 163, 230, 53)
            strokePaint.strokeWidth = 3f
            canvas.drawCircle(t.x, t.y, t.radius * 0.85f, strokePaint)
        }
    }

    private fun drawTelegraphs(canvas: Canvas, engine: GameEngine) {
        for (t in engine.telegraphs) {
            val frac = 1f - (t.timer / t.maxTimer).coerceIn(0f, 1f)
            paint.color = Color.argb(58, 239, 68, 68)
            canvas.drawCircle(t.x, t.y, t.radius, paint)
            paint.color = Color.argb(115, 239, 68, 68)
            canvas.drawCircle(t.x, t.y, t.radius * frac, paint)
            strokePaint.color = Color.argb(230, 252, 165, 165)
            strokePaint.strokeWidth = 3f
            canvas.drawCircle(t.x, t.y, t.radius, strokePaint)
        }
    }

    private fun drawHazards(canvas: Canvas, engine: GameEngine) {
        for (h in engine.level.hazards) {
            if (h.type == HazardType.SPIKE) {
                tmpRect.set(h.x - 28f, h.y - 28f, h.x + 28f, h.y + 28f)
                paint.color = if (h.active) Color.parseColor("#7F1D1D") else Color.parseColor("#334155")
                canvas.drawRoundRect(tmpRect, 8f, 8f, paint)
                for (ox in listOf(-14f, 0f, 14f)) for (oy in listOf(-14f, 0f, 14f)) {
                    paint.color = if (h.active) Color.parseColor("#F1F5F9") else Color.parseColor("#1E293B")
                    canvas.drawCircle(h.x + ox, h.y + oy, if (h.active) 5.5f else 3f, paint)
                }
            } else {
                paint.color = if (h.disabledTimer > 0f) Color.parseColor("#475569") else Color.parseColor("#1E293B")
                canvas.drawCircle(h.x, h.y, 16f, paint)
                val rad = Math.toRadians(h.angleDeg.toDouble())
                paint.color = if (h.disabledTimer > 0f) Color.parseColor("#22C55E") else Color.parseColor("#EF4444")
                canvas.drawCircle(h.x + cos(rad).toFloat() * 10f, h.y + sin(rad).toFloat() * 10f, 5.5f, paint)
            }
        }
    }

    private fun drawDoorsAndSwitches(canvas: Canvas, engine: GameEngine) {
        for (sw in engine.level.switches) {
            val bmp = SpriteBank.get(if (sw.isTerminal) "props/terminal" else "props/switch")
            tmpRect.set(sw.cx - 28f, sw.cy - 28f, sw.cx + 28f, sw.cy + 28f)
            paint.alpha = 255
            canvas.drawBitmap(bmp, null, tmpRect, paint)
            strokePaint.color = if (sw.activated) Color.parseColor("#22C55E") else Color.parseColor("#FACC15")
            strokePaint.strokeWidth = 3f
            canvas.drawCircle(sw.cx, sw.cy, 30f, strokePaint)
        }
        for (d in engine.level.doors) {
            if ((d.type == DoorType.GLASS && d.broken) || (d.type == DoorType.IRON && d.open) ||
                (d.type == DoorType.GATE && d.open) || (d.type == DoorType.LASER && d.disabledTimer > 0f)) continue

            val bmpKey = when (d.type) {
                DoorType.GLASS -> "props/door_glass"
                DoorType.IRON -> "props/door_iron"
                DoorType.SLIDING -> "props/door_sliding"
                DoorType.GATE -> "props/gate_closed"
                DoorType.LASER -> "props/door_laser"
            }
            val slideOff = if (d.type == DoorType.SLIDING) d.openProgress * 56f else 0f
            tmpRect.set(d.cx - 38f + slideOff, d.cy - 34f, d.cx + 38f + slideOff, d.cy + 34f)
            paint.alpha = if (d.type == DoorType.GLASS) 195 else 255
            canvas.drawBitmap(SpriteBank.get(bmpKey), null, tmpRect, paint)
            paint.alpha = 255
            if (d.type == DoorType.GLASS && d.breakHold > 0.05f) {
                drawMiniBar(canvas, d.cx, d.cy - 44f, 56f, d.breakHold / 0.45f, Color.parseColor("#38BDF8"))
            } else if (d.type == DoorType.IRON && !d.open) {
                drawOutlinedText(canvas, "KEY", d.cx, d.cy - 38f, 16f, Color.parseColor("#FACC15"))
            }
        }
    }

    private fun drawProps(canvas: Canvas, engine: GameEngine) {
        for (pr in engine.level.props) {
            if (pr.destroyed) continue
            paint.color = Color.argb(85, 0, 0, 0)
            canvas.drawOval(pr.x - pr.radius, pr.y - pr.radius * 0.55f + 12f, pr.x + pr.radius, pr.y + pr.radius * 0.65f + 12f, paint)
            val sz = pr.radius * 2.3f
            tmpRect.set(pr.x - sz * 0.5f, pr.y - sz * 0.5f, pr.x + sz * 0.5f, pr.y + sz * 0.5f)
            paint.alpha = 255
            canvas.drawBitmap(SpriteBank.get(pr.sprite), null, tmpRect, paint)
        }
    }

    private fun drawBushes(canvas: Canvas, engine: GameEngine) {
        for (b in engine.level.bushes) {
            val nearPlayer = !engine.demoMode && hypot(engine.player.x - b.x, engine.player.y - b.y) < b.radius + 14f
            paint.alpha = if (nearPlayer) 145 else 240
            tmpRect.set(b.x - b.radius, b.y - b.radius, b.x + b.radius, b.y + b.radius)
            canvas.drawBitmap(SpriteBank.get(b.sprite), null, tmpRect, paint)
            paint.alpha = 255
        }
    }

    private fun drawSmokeCloud(canvas: Canvas, engine: GameEngine) {
        if (engine.player.smokeTimer <= 0f) return
        paint.color = Color.argb(140, 203, 213, 225)
        canvas.drawCircle(engine.player.smokeX, engine.player.smokeY, 130f, paint)
        strokePaint.color = Color.argb(165, 241, 245, 249)
        strokePaint.strokeWidth = 3f
        canvas.drawCircle(engine.player.smokeX, engine.player.smokeY, 130f, strokePaint)
    }

    private fun drawChestsAndPickups(canvas: Canvas, engine: GameEngine) {
        for (ch in engine.level.chests) {
            paint.alpha = if (ch.opened) 90 else 255
            val pulse = if (!ch.opened) 1f + sin(engine.elapsedTime * 4f) * 0.05f else 1f
            val r = 32f * pulse
            tmpRect.set(ch.x - r, ch.y - r, ch.x + r, ch.y + r)
            canvas.drawBitmap(SpriteBank.get(ch.sprite), null, tmpRect, paint)
            paint.alpha = 255
            if (!ch.opened && ch.openProgress > 0.02f) {
                drawMiniBar(canvas, ch.x, ch.y - 40f, 58f, ch.openProgress / 0.85f, Color.parseColor("#FACC15"))
            }
        }
        for (pk in engine.level.pickups) {
            if (pk.collected) continue
            val bob = sin(pk.bobPhase + engine.elapsedTime * 2f) * 5f
            val glowCol = when (pk.type) {
                PickupType.HEALTH_ORB, PickupType.FIRST_AID -> Color.argb(95, 34, 197, 94)
                PickupType.SPEED_ORB -> Color.argb(105, 56, 189, 248)
                PickupType.SHIELD_ORB -> Color.argb(105, 96, 165, 250)
                PickupType.DAMAGE_ORB -> Color.argb(115, 239, 68, 68)
                PickupType.INTEL -> Color.argb(125, 56, 189, 248)
                else -> Color.argb(95, 250, 204, 21)
            }
            paint.color = glowCol
            canvas.drawCircle(pk.x, pk.y + bob, 26f + sin(engine.elapsedTime * 6f) * 4f, paint)
            tmpRect.set(pk.x - 24f, pk.y - 24f + bob, pk.x + 24f, pk.y + 24f + bob)
            canvas.drawBitmap(SpriteBank.get(pk.sprite), null, tmpRect, paint)
        }
    }

    private fun drawCashNotes(canvas: Canvas, engine: GameEngine) {
        val bmp = SpriteBank.get("pickups/cash")
        for (n in engine.cashNotes) {
            tmpRect.set(n.x - 15f, n.y - 13f, n.x + 15f, n.y + 13f)
            canvas.drawBitmap(bmp, null, tmpRect, paint)
        }
    }

    /**
     * Snappy 0.55s death fade-out animation (spins & shrinks away cleanly so bodies vanish fast!).
     */
    private fun drawDeadBodies(canvas: Canvas, engine: GameEngine) {
        val maxDur = 0.55f
        for (e in engine.level.enemies) {
            if (e.alive || e.deathTimer >= maxDur) continue
            val frac = 1f - (e.deathTimer / maxDur).coerceIn(0f, 1f)
            paint.alpha = (frac * 210).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(e.x, e.y)
            canvas.rotate(e.facingDeg - 90f + (1f - frac) * 95f * e.deathSpin)
            val s = 0.55f + frac * 0.45f
            canvas.scale(s, s)
            val r = 32f * e.scale
            tmpRect.set(-r, -r, r, r)
            canvas.drawBitmap(SpriteBank.get(e.displaySprite()), null, tmpRect, paint)
            canvas.restore()
            paint.alpha = 255
        }
        for (d in engine.level.dogs) {
            if (d.alive || d.deathTimer >= maxDur) continue
            val frac = 1f - (d.deathTimer / maxDur).coerceIn(0f, 1f)
            paint.alpha = (frac * 210).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(d.x, d.y)
            canvas.scale(0.55f + frac * 0.45f, 0.55f + frac * 0.45f)
            tmpRect.set(-24f, -24f, 24f, 24f)
            canvas.drawBitmap(SpriteBank.get(d.def.sprite), null, tmpRect, paint)
            canvas.restore()
            paint.alpha = 255
        }
    }

    private fun drawAnimatedFeet(canvas: Canvas, stridePhase: Float, moveRatio: Float, scale: Float) {
        if (moveRatio < 0.08f) return
        val swing = sin(stridePhase) * 11f * moveRatio * scale
        val footW = 7f * scale
        val footH = 10f * scale
        paint.color = Color.parseColor("#1E293B")
        // Left & right animated boots swinging back and forth under character
        tmpRect.set(-14f * scale - footW * 0.5f, swing - footH * 0.5f, -14f * scale + footW * 0.5f, swing + footH * 0.5f)
        canvas.drawRoundRect(tmpRect, 4f, 4f, paint)
        tmpRect.set(14f * scale - footW * 0.5f, -swing - footH * 0.5f, 14f * scale + footW * 0.5f, -swing + footH * 0.5f)
        canvas.drawRoundRect(tmpRect, 4f, 4f, paint)
    }

    private fun drawDogs(canvas: Canvas, engine: GameEngine) {
        for (d in engine.level.dogs) {
            if (!d.alive) continue
            paint.color = Color.argb(80, 0, 0, 0)
            canvas.drawOval(d.x - 22f, d.y - 6f, d.x + 22f, d.y + 18f, paint)
            canvas.save()
            canvas.translate(d.x, d.y)
            canvas.rotate(d.facingDeg - 90f + sin(d.stridePhase) * 5f)
            tmpRect.set(-28f, -28f, 28f, 28f)
            canvas.drawBitmap(SpriteBank.get(d.def.sprite), null, tmpRect, paint)
            canvas.restore()
            if (d.alertTimer > 0f) drawOutlinedText(canvas, "!", d.x, d.y - 36f, 24f, Color.parseColor("#FB923C"))
        }
    }

    private fun drawEnemies(canvas: Canvas, engine: GameEngine) {
        for (e in engine.level.enemies) {
            if (!e.alive) continue
            val r = 34f * e.scale
            // Ground drop shadow
            paint.color = Color.argb(95, 0, 0, 0)
            canvas.drawOval(e.x - r * 0.68f, e.y - r * 0.32f + 12f, e.x + r * 0.68f, e.y + r * 0.58f + 12f, paint)

            if (e.isWorldBoss || e.isMiniBoss) {
                strokePaint.color = if (e.enraged) Color.parseColor("#EF4444") else Color.parseColor("#F59E0B")
                strokePaint.strokeWidth = if (e.isWorldBoss) 5f else 3.5f
                canvas.drawCircle(e.x, e.y, r + 3f + sin(engine.elapsedTime * 7f) * 3f, strokePaint)
            }

            // Mech Master glowing RED weak core on back!
            if (e.isWorldBoss && e.bossId.startsWith("mech_master")) {
                val backRad = Math.toRadians((e.facingDeg + 180f).toDouble())
                val cx = e.x + cos(backRad).toFloat() * (r * 0.78f)
                val cy = e.y + sin(backRad).toFloat() * (r * 0.78f)
                paint.color = Color.argb(230, 239, 68, 68)
                canvas.drawCircle(cx, cy, 13f + sin(engine.elapsedTime * 10f) * 3f, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(cx, cy, 5f, paint)
            }

            val sway = sin(e.stridePhase) * 4.5f * e.moveRatio
            val kick = e.recoil * 6f
            canvas.save()
            canvas.translate(e.x, e.y)
            canvas.rotate(e.facingDeg - 90f + sway)
            drawAnimatedFeet(canvas, e.stridePhase, e.moveRatio, e.scale)
            canvas.translate(0f, -kick)
            val squash = 1f + sin(e.stridePhase * 2f) * 0.035f * e.moveRatio
            canvas.scale(squash, 2f - squash)
            paint.alpha = (e.cloakAlpha * 255).toInt().coerceIn(55, 255)
            tmpRect.set(-r, -r, r, r)
            canvas.drawBitmap(SpriteBank.get(e.displaySprite()), null, tmpRect, paint)
            if (e.hitFlash > 0f) {
                paint.color = Color.argb(175, 255, 255, 255)
                canvas.drawCircle(0f, 0f, r * 0.72f, paint)
            }
            paint.alpha = 255
            canvas.restore()

            if (e.energyShield > 0) {
                strokePaint.color = Color.argb(200, 56, 189, 248)
                strokePaint.strokeWidth = 3f
                canvas.drawCircle(e.x, e.y, r + 2f, strokePaint)
            }

            // Overhead HP bar: bold Boss life bar directly on top of ALL bosses (Mini & World), segmented bar on multi-HP elites
            if (e.isWorldBoss || e.isMiniBoss) {
                drawOverheadLifeBar(
                    canvas, e.x, e.y - r - 20f,
                    w = if (e.isWorldBoss) 94f else 74f,
                    h = if (e.isWorldBoss) 13f else 11f,
                    hp = e.hp, maxHp = e.maxHp, shield = 0,
                    fillCol = if (e.enraged) Color.parseColor("#DC2626") else Color.parseColor("#EF4444"),
                    label = "${e.hp}/${e.maxHp}"
                )
            } else if (e.maxHp > 1) {
                drawSegmentedHpBar(canvas, e.x, e.y - r - 14f, e.hp, e.maxHp)
            }

            when {
                e.bossStunTimer > 0f -> drawOutlinedText(canvas, "STUNNED!", e.x, e.y - r - 30f, 20f, Color.parseColor("#FACC15"))
                e.state == EnemyState.SUSPICIOUS -> drawOutlinedText(canvas, "?", e.x, e.y - r - 22f, 30f, Color.parseColor("#FACC15"))
                e.state == EnemyState.ALERT -> drawOutlinedText(canvas, "!", e.x, e.y - r - 22f, 32f, Color.parseColor("#EF4444"))
            }
        }
    }

    private fun drawOverheadLifeBar(
        canvas: Canvas, cx: Float, y: Float, w: Float, h: Float,
        hp: Int, maxHp: Int, shield: Int, fillCol: Int, label: String
    ) {
        val frac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        val left = cx - w * 0.5f
        // Outer dark border
        paint.color = Color.parseColor("#0F172A")
        canvas.drawRoundRect(RectF(left - 2.5f, y - 2.5f, left + w + 2.5f, y + h + 2.5f), 6f, 6f, paint)
        // Track background
        paint.color = Color.parseColor("#1E293B")
        canvas.drawRoundRect(RectF(left, y, left + w, y + h), 4f, 4f, paint)
        // Main HP fill
        if (frac > 0f) {
            paint.color = fillCol
            canvas.drawRoundRect(RectF(left, y, left + w * frac, y + h), 4f, 4f, paint)
        }
        // Optional shield overlay bar along bottom edge
        if (shield > 0) {
            val sFrac = (shield.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
            paint.color = Color.parseColor("#38BDF8")
            canvas.drawRoundRect(RectF(left, y + h - 3.5f, left + w * sFrac, y + h), 2f, 2f, paint)
        }
        drawOutlinedText(canvas, label, cx, y + h - 1.5f, (h + 2.5f).coerceIn(11f, 15f), Color.WHITE)
    }

    private fun drawSegmentedHpBar(canvas: Canvas, cx: Float, y: Float, hp: Int, maxHp: Int) {
        val segs = maxHp.coerceIn(2, 6)
        val segW = 14f; val gap = 2.5f
        val totalW = segs * segW + (segs - 1) * gap
        val startX = cx - totalW * 0.5f
        val filled = ceil((hp.toFloat() / maxHp) * segs).toInt().coerceIn(0, segs)

        paint.color = Color.parseColor("#0F172A")
        canvas.drawRoundRect(RectF(startX - 3f, y - 3f, startX + totalW + 3f, y + 11f), 4f, 4f, paint)
        for (i in 0 until segs) {
            val sx = startX + i * (segW + gap)
            paint.color = if (i < filled) Color.parseColor("#EF4444") else Color.parseColor("#334155")
            canvas.drawRoundRect(RectF(sx, y, sx + segW, y + 8f), 2f, 2f, paint)
        }
    }

    private fun drawPlayer(canvas: Canvas, engine: GameEngine) {
        val p = engine.player
        val ch = GameData.characterById(SaveManager.state.selectedCharacter)
        val auraCol = try { Color.parseColor(ch.auraColor) } catch (_: Exception) { Color.parseColor("#22C55E") }

        paint.color = Color.argb(105, 0, 0, 0)
        canvas.drawOval(p.x - 22f, p.y - 6f, p.x + 22f, p.y + 18f, paint)

        // Subtle stealth / power rings
        if (p.inBush || p.shadowCloakTimer > 0f || p.hiddenBySmoke) {
            strokePaint.color = Color.argb(180, 74, 222, 128); strokePaint.strokeWidth = 3f
            canvas.drawCircle(p.x, p.y, 34f, strokePaint)
        }
        if (p.damageOrbTimer > 0f || p.doubleStabTimer > 0f) {
            strokePaint.color = Color.argb(210, 239, 68, 68); strokePaint.strokeWidth = 3.5f
            canvas.drawCircle(p.x, p.y, 37f, strokePaint)
        }
        if (p.shield > 0) {
            strokePaint.color = Color.argb(195, 96, 165, 250); strokePaint.strokeWidth = 3f
            canvas.drawCircle(p.x, p.y, 39f, strokePaint)
        }
        if (ch.tab == "legendary") {
            paint.color = Color.argb(55, Color.red(auraCol), Color.green(auraCol), Color.blue(auraCol))
            canvas.drawCircle(p.x, p.y, 38f + sin(engine.elapsedTime * 6f) * 4f, paint)
        }

        // Knife slash arc
        if (p.stabSlashLife > 0f) {
            strokePaint.color = Color.argb((255 * (p.stabSlashLife / 0.22f)).toInt(), 248, 250, 252)
            strokePaint.strokeWidth = 11f
            tmpRect.set(p.x - 58f, p.y - 58f, p.x + 58f, p.y + 58f)
            canvas.drawArc(tmpRect, p.stabSlashAngle - 55f, 110f, false, strokePaint)
        }

        val sway = sin(p.stridePhase) * 5f * p.moveRatio
        val kick = p.gunRecoil * 6f
        val squash = 1f + sin(p.stridePhase * 2f) * 0.04f * p.moveRatio

        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.facingDeg - 90f + sway)
        drawAnimatedFeet(canvas, p.stridePhase, p.moveRatio, 1.05f)
        canvas.translate(0f, -kick)
        canvas.scale(squash, 2f - squash)
        paint.alpha = if (p.shadowCloakTimer > 0f) 115 else if (p.inBush) 185 else 255
        tmpRect.set(-34f, -34f, 34f, 34f)
        canvas.drawBitmap(SpriteBank.get(ch.sprite), null, tmpRect, paint)
        if (p.hitFlash > 0f) {
            paint.color = Color.argb(150, 239, 68, 68)
            canvas.drawCircle(0f, 0f, 26f, paint)
        }
        paint.alpha = 255
        canvas.restore()

        // Crisp overhead life bar directly on top of the main character!
        val hpFrac = (p.hp.toFloat() / p.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        val hpCol = when {
            hpFrac > 0.5f -> Color.parseColor("#22C55E")
            hpFrac > 0.25f -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#EF4444")
        }
        drawOverheadLifeBar(
            canvas, p.x, p.y - 46f,
            w = 72f, h = 11f,
            hp = p.hp, maxHp = p.maxHp, shield = p.shield,
            fillCol = hpCol,
            label = if (p.shield > 0) "${p.hp}+${p.shield}" else "${p.hp}"
        )
    }

    private fun drawBullets(canvas: Canvas, engine: GameEngine) {
        for (b in engine.bullets) {
            if (b.isPlayerGrenade) {
                paint.color = Color.parseColor("#22C55E")
                canvas.drawCircle(b.x, b.y, 10f, paint)
                strokePaint.color = Color.WHITE; strokePaint.strokeWidth = 2.5f
                canvas.drawCircle(b.x, b.y, 10f, strokePaint)
            } else {
                // Sleek glowing bullet tracer
                val tailLen = if (b.isPlayerBullet) 0.045f else 0.032f
                strokePaint.color = Color.argb(160, Color.red(b.color), Color.green(b.color), Color.blue(b.color))
                strokePaint.strokeWidth = if (b.isFlame) 11f else if (b.isPlayerBullet) 6f else 4.5f
                canvas.drawLine(b.x, b.y, b.x - b.vx * tailLen, b.y - b.vy * tailLen, strokePaint)
                paint.color = Color.WHITE
                canvas.drawCircle(b.x, b.y, if (b.isFlame) 7f else 4.5f, paint)
            }
        }
    }

    private fun drawVfx(canvas: Canvas, engine: GameEngine) {
        for (v in engine.vfx) {
            val frac = (v.life / v.maxLife).coerceIn(0f, 1f)
            paint.alpha = (frac * 255).toInt()
            if (v.sprite.isNotEmpty()) {
                val r = v.size * 0.5f * (1f + (1f - frac) * 0.35f)
                tmpRect.set(v.x - r, v.y - r, v.x + r, v.y + r)
                canvas.drawBitmap(SpriteBank.get(v.sprite), null, tmpRect, paint)
            } else {
                paint.color = v.color
                paint.alpha = (frac * Color.alpha(v.color)).toInt()
                canvas.drawCircle(v.x, v.y, v.size * frac, paint)
            }
            paint.alpha = 255
        }
    }

    private fun drawFloatingTexts(canvas: Canvas, engine: GameEngine) {
        for (t in engine.texts) {
            val alpha = (t.life / 0.78f).coerceIn(0f, 1f)
            drawOutlinedText(canvas, t.text, t.x, t.y, 22f * t.scale, t.color, (alpha * 255).toInt())
        }
    }

    private fun drawHud(canvas: Canvas, engine: GameEngine, w: Int, h: Int, topInset: Int, bottomInset: Int) {
        val pad = 26f
        val topY = topInset + 22f

        // Top-left: Stylish green crosshair icon + crisp bold white kill counter (matches reference image #1!)
        val cx = pad + 34f
        val cy = topY + 34f
        strokePaint.color = Color.parseColor("#0F172A"); strokePaint.strokeWidth = 9f
        canvas.drawCircle(cx, cy, 24f, strokePaint)
        strokePaint.color = Color.parseColor("#22C55E"); strokePaint.strokeWidth = 5f
        canvas.drawCircle(cx, cy, 24f, strokePaint)
        canvas.drawLine(cx - 32f, cy, cx + 32f, cy, strokePaint)
        canvas.drawLine(cx, cy - 32f, cx, cy + 32f, strokePaint)
        paint.color = Color.parseColor("#22C55E")
        canvas.drawCircle(cx, cy, 6f, paint)
        drawOutlinedText(canvas, "${engine.kills}/${engine.totalEnemies}", cx + 92f, cy + 16f, 44f, Color.WHITE)

        // Top-center: Level & Cash pill
        tmpRect.set(w * 0.5f - 96f, topY + 4f, w * 0.5f + 96f, topY + 62f)
        paint.color = Color.argb(205, 15, 23, 42)
        canvas.drawRoundRect(tmpRect, 20f, 20f, paint)
        strokePaint.color = if (engine.level.type != "normal") Color.parseColor("#EF4444") else Color.parseColor("#F59E0B")
        strokePaint.strokeWidth = 3f
        canvas.drawRoundRect(tmpRect, 20f, 20f, strokePaint)
        drawOutlinedText(canvas, "LVL ${engine.level.levelId}", tmpRect.centerX(), tmpRect.centerY() + 1f, 21f, Color.parseColor("#FACC15"))
        drawOutlinedText(canvas, "$${SaveManager.state.cash + engine.cashCollected}", tmpRect.centerX(), tmpRect.centerY() + 23f, 16f, Color.parseColor("#4ADE80"))

        // Top-right: Pause button
        pauseBtn.set(w - pad - 66f, topY + 2f, w - pad, topY + 64f)
        paint.color = Color.argb(210, 15, 23, 42)
        canvas.drawRoundRect(pauseBtn, 18f, 18f, paint)
        strokePaint.color = Color.parseColor("#475569"); strokePaint.strokeWidth = 3f
        canvas.drawRoundRect(pauseBtn, 18f, 18f, strokePaint)
        paint.color = Color.WHITE
        canvas.drawRect(pauseBtn.centerX() - 12f, pauseBtn.centerY() - 14f, pauseBtn.centerX() - 4f, pauseBtn.centerY() + 14f, paint)
        canvas.drawRect(pauseBtn.centerX() + 4f, pauseBtn.centerY() - 14f, pauseBtn.centerX() + 12f, pauseBtn.centerY() + 14f, paint)

        // Compact HP & Shield pill below kill counter
        val hpY = topY + 78f
        val barW = 220f
        tmpRect.set(pad, hpY, pad + barW, hpY + 26f)
        paint.color = Color.argb(215, 15, 23, 42)
        canvas.drawRoundRect(tmpRect, 13f, 13f, paint)
        val hpFrac = (engine.player.hp.toFloat() / engine.player.maxHp).coerceIn(0f, 1f)
        paint.color = when {
            hpFrac > 0.5f -> Color.parseColor("#22C55E")
            hpFrac > 0.25f -> Color.parseColor("#F59E0B")
            else -> Color.parseColor("#EF4444")
        }
        if (hpFrac > 0f) {
            tmpRect.set(pad + 3f, hpY + 3f, pad + 3f + (barW - 6f) * hpFrac, hpY + 23f)
            canvas.drawRoundRect(tmpRect, 10f, 10f, paint)
        }
        drawOutlinedText(canvas, "${engine.player.hp}/${engine.player.maxHp}" + if (engine.player.shield > 0) " +${engine.player.shield}S" else "", pad + barW * 0.5f, hpY + 19f, 16f, Color.WHITE)

        // Active orb timers
        var orbY = hpY + 36f
        if (engine.player.speedOrbTimer > 0f) { drawOutlinedText(canvas, "⚡ SPD ${engine.player.speedOrbTimer.toInt() + 1}s", pad + 64f, orbY + 14f, 16f, Color.parseColor("#38BDF8")); orbY += 24f }
        if (engine.player.damageOrbTimer > 0f) { drawOutlinedText(canvas, "★ POWER ${engine.player.damageOrbTimer.toInt() + 1}s", pad + 72f, orbY + 14f, 16f, Color.parseColor("#FACC15")); orbY += 24f }
        if (engine.player.keys > 0) { drawOutlinedText(canvas, "🔑 x${engine.player.keys}", pad + 44f, orbY + 14f, 16f, Color.parseColor("#FACC15")) }

        // Boss HP bar
        val boss = engine.level.enemies.firstOrNull { it.alive && (it.isWorldBoss || it.isMiniBoss) }
        if (boss != null) {
            val by = hpY + 42f
            val bw = w * 0.72f
            val bx = (w - bw) * 0.5f
            tmpRect.set(bx, by, bx + bw, by + 32f)
            paint.color = Color.argb(230, 15, 23, 42)
            canvas.drawRoundRect(tmpRect, 16f, 16f, paint)
            val bf = (boss.hp.toFloat() / boss.maxHp).coerceIn(0f, 1f)
            paint.color = if (boss.enraged) Color.parseColor("#DC2626") else Color.parseColor("#EF4444")
            tmpRect.set(bx + 3f, by + 3f, bx + 3f + (bw - 6f) * bf, by + 29f)
            canvas.drawRoundRect(tmpRect, 13f, 13f, paint)
            drawOutlinedText(canvas, "${boss.bossName.ifEmpty { boss.def.name }}  ${boss.hp}/${boss.maxHp}", w * 0.5f, by + 22f, 16f, Color.WHITE)
        }

        // Compact Minimap (top-right under pause)
        drawMinimap(canvas, engine, w - pad - 114f, topY + 76f, 114f)

        // Bottom-left: Stylish Gold-Rimmed Grenade Button with red count badge (matches reference image #1!)
        val gSize = 116f
        val gY = h - bottomInset - 140f
        grenadeBtn.set(pad, gY, pad + gSize, gY + gSize)
        val gReady = engine.player.grenadesLeft > 0 && engine.player.grenadeCooldown <= 0f
        paint.color = if (gReady) Color.parseColor("#0284C7") else Color.parseColor("#334155")
        canvas.drawOval(grenadeBtn, paint)
        strokePaint.color = if (gReady) Color.parseColor("#FACC15") else Color.parseColor("#64748B")
        strokePaint.strokeWidth = 7f
        canvas.drawOval(grenadeBtn, strokePaint)
        // Draw crisp stylized grenade icon inside
        val gcx = grenadeBtn.centerX(); val gcy = grenadeBtn.centerY() + 6f
        paint.color = if (gReady) Color.parseColor("#84CC16") else Color.parseColor("#64748B")
        canvas.drawOval(gcx - 24f, gcy - 24f, gcx + 24f, gcy + 28f, paint)
        strokePaint.color = Color.parseColor("#1E293B"); strokePaint.strokeWidth = 3f
        canvas.drawOval(gcx - 24f, gcy - 24f, gcx + 24f, gcy + 28f, strokePaint)
        paint.color = Color.parseColor("#CBD5E1")
        canvas.drawRect(gcx - 9f, gcy - 36f, gcx + 9f, gcy - 22f, paint)
        // Red count badge
        paint.color = if (engine.player.grenadesLeft > 0) Color.parseColor("#EF4444") else Color.parseColor("#475569")
        canvas.drawCircle(grenadeBtn.right - 12f, grenadeBtn.bottom - 12f, 20f, paint)
        strokePaint.color = Color.WHITE; strokePaint.strokeWidth = 2.5f
        canvas.drawCircle(grenadeBtn.right - 12f, grenadeBtn.bottom - 12f, 20f, strokePaint)
        drawOutlinedText(
            canvas,
            if (engine.player.grenadeCooldown > 0f) "${engine.player.grenadeCooldown.toInt() + 1}" else "${engine.player.grenadesLeft}",
            grenadeBtn.right - 12f, grenadeBtn.bottom - 5f, 18f, Color.WHITE
        )

        // Bottom-right optional Skill & Ally buttons
        val btnSize = 96f
        val baseY = h - bottomInset - 128f
        val ch = GameData.characterById(SaveManager.state.selectedCharacter)
        if (ch.skill != "none") {
            skillBtn.set(w - pad - btnSize, baseY, w - pad, baseY + btnSize)
            val label = when (ch.skill) {
                "shadow_cloak" -> "CLOAK"
                "double_stab" -> "2xDMG"
                "dodge_roll" -> "ROLL"
                else -> "SMOKE"
            }
            drawActionButton(canvas, skillBtn, label, engine.player.skillCooldown, Color.parseColor("#A855F7"))
        } else skillBtn.setEmpty()

        if (SaveManager.state.selectedAlly.isNotEmpty() && !engine.player.allyUsed) {
            val ax = if (skillBtn.isEmpty) w - pad - btnSize else w - pad - btnSize * 2 - 16f
            allyBtn.set(ax, baseY, ax + btnSize, baseY + btnSize)
            drawActionButton(canvas, allyBtn, SaveManager.state.selectedAlly.uppercase().take(5), 0f, Color.parseColor("#38BDF8"))
        } else allyBtn.setEmpty()

        // Tutorial tip banner (centered cleanly above bottom buttons)
        if (engine.tutorialTimer > 0f) {
            GameData.tutorialTips[engine.level.levelId]?.let { tip ->
                tmpRect.set(pad + 132f, gY + 18f, w - pad - 14f, gY + 96f)
                paint.color = Color.argb(215, 15, 23, 42)
                canvas.drawRoundRect(tmpRect, 18f, 18f, paint)
                strokePaint.color = Color.parseColor("#22C55E"); strokePaint.strokeWidth = 2.5f
                canvas.drawRoundRect(tmpRect, 18f, 18f, strokePaint)
                drawOutlinedText(canvas, tip, tmpRect.centerX(), tmpRect.centerY() + 6f, 15.5f, Color.WHITE)
            }
        }

        if (engine.activeStatusTimer > 0f && engine.activeStatusBanner.isNotEmpty()) {
            drawOutlinedText(canvas, engine.activeStatusBanner, w * 0.5f, hpY + 95f, 22f, Color.parseColor("#4ADE80"))
        }

        if (engine.bossSplashTimer > 0f) {
            paint.color = Color.argb((190 * (engine.bossSplashTimer / 2.0f).coerceIn(0f, 1f)).toInt(), 127, 29, 29)
            canvas.drawRect(0f, h * 0.36f, w.toFloat(), h * 0.52f, paint)
            drawOutlinedText(canvas, "⚠ ${engine.level.bossTitle} ⚠", w * 0.5f, h * 0.43f, 38f, Color.parseColor("#FACC15"))
            drawOutlinedText(canvas, engine.level.bossSubtitle, w * 0.5f, h * 0.48f, 20f, Color.WHITE)
        }
    }

    private fun drawActionButton(canvas: Canvas, rect: RectF, label: String, cd: Float, col: Int) {
        val ready = cd <= 0f
        paint.color = if (ready) Color.argb(225, Color.red(col), Color.green(col), Color.blue(col)) else Color.argb(175, 30, 41, 59)
        canvas.drawOval(rect, paint)
        strokePaint.color = if (ready) Color.parseColor("#FACC15") else Color.parseColor("#64748B")
        strokePaint.strokeWidth = 4f
        canvas.drawOval(rect, strokePaint)
        drawOutlinedText(canvas, if (ready) label else "${cd.toInt() + 1}s", rect.centerX(), rect.centerY() + 7f, 18f, Color.WHITE)
    }

    private fun drawMinimap(canvas: Canvas, engine: GameEngine, x: Float, y: Float, size: Float) {
        val lvl = engine.level
        tmpRect.set(x, y, x + size, y + size)
        paint.color = Color.argb(195, 11, 17, 32)
        canvas.drawRoundRect(tmpRect, 12f, 12f, paint)
        strokePaint.color = Color.parseColor("#475569"); strokePaint.strokeWidth = 2f
        canvas.drawRoundRect(tmpRect, 12f, 12f, strokePaint)

        val sx = (size - 10f) / lvl.width
        val sy = (size - 10f) / lvl.height
        val ox = x + 5f; val oy = y + 5f

        paint.color = Color.parseColor("#78522E")
        for (ty in 0 until lvl.height) for (tx in 0 until lvl.width) {
            if (lvl.grid[ty][tx] == 1) canvas.drawRect(ox + tx * sx, oy + ty * sy, ox + (tx + 1) * sx, oy + (ty + 1) * sy, paint)
        }
        lvl.pickups.firstOrNull { !it.collected && it.type == PickupType.INTEL }?.let {
            paint.color = Color.parseColor("#38BDF8")
            canvas.drawCircle(ox + (it.x / TILE_SIZE) * sx, oy + (it.y / TILE_SIZE) * sy, 3.2f, paint)
        }
        for (e in lvl.enemies) {
            if (!e.alive) continue
            paint.color = if (e.isWorldBoss || e.isMiniBoss) Color.parseColor("#F43F5E") else Color.parseColor("#EF4444")
            canvas.drawCircle(ox + (e.x / TILE_SIZE) * sx, oy + (e.y / TILE_SIZE) * sy, if (e.isWorldBoss) 4.8f else 3f, paint)
        }
        paint.color = Color.parseColor("#22C55E")
        canvas.drawCircle(ox + (engine.player.x / TILE_SIZE) * sx, oy + (engine.player.y / TILE_SIZE) * sy, 3.8f, paint)
    }

    private fun drawJoystick(canvas: Canvas, engine: GameEngine) {
        if (!engine.joyActive) return
        paint.color = Color.argb(55, 255, 255, 255)
        canvas.drawCircle(engine.joyOriginX, engine.joyOriginY, 104f, paint)
        strokePaint.color = Color.argb(155, 255, 255, 255); strokePaint.strokeWidth = 3f
        canvas.drawCircle(engine.joyOriginX, engine.joyOriginY, 104f, strokePaint)
        paint.color = Color.argb(200, 34, 197, 94)
        canvas.drawCircle(engine.joyCurX, engine.joyCurY, 42f, paint)
        strokePaint.color = Color.WHITE
        canvas.drawCircle(engine.joyCurX, engine.joyCurY, 42f, strokePaint)
    }

    private fun drawMiniBar(canvas: Canvas, cx: Float, y: Float, w: Float, frac: Float, col: Int) {
        val f = frac.coerceIn(0f, 1f)
        paint.color = Color.argb(210, 15, 23, 42)
        canvas.drawRoundRect(RectF(cx - w * 0.5f, y, cx + w * 0.5f, y + 8f), 4f, 4f, paint)
        paint.color = col
        canvas.drawRoundRect(RectF(cx - w * 0.5f + 1f, y + 1f, cx - w * 0.5f + 1f + (w - 2f) * f, y + 7f), 3f, 3f, paint)
    }

    private fun drawOutlinedText(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, alpha: Int = 255) {
        textPaint.textSize = size
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = (size * 0.2f).coerceAtLeast(3.5f)
        textPaint.color = Color.argb(alpha, 8, 12, 22)
        canvas.drawText(text, x, y, textPaint)
        textPaint.style = Paint.Style.FILL
        textPaint.color = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        canvas.drawText(text, x, y, textPaint)
    }
}
