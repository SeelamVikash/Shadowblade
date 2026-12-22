package com.shadowblade.stealth.game

import android.content.Context
import com.shadowblade.stealth.core.*
import com.shadowblade.stealth.level.LevelGenerator
import java.util.ArrayDeque
import kotlin.math.*
import kotlin.random.Random

data class LevelResult(
    val levelId: Int,
    val victory: Boolean,
    val stars: Int,
    val cashEarned: Int,
    val gemsEarned: Int,
    val kills: Int,
    val totalEnemies: Int,
    val timeS: Float,
    val noDamage: Boolean,
    val gotIntel: Boolean,
    val chestRewardText: String = "",
    val isBoss: Boolean = false
)

class GameEngine(private val context: Context) {
    lateinit var level: GeneratedLevel
    lateinit var player: PlayerEntity

    val bullets = ArrayList<BulletEntity>(96)
    val cashNotes = ArrayList<CashNote>(64)
    val vfx = ArrayList<VfxParticle>(128)
    val texts = ArrayList<FloatingText>(32)
    val telegraphs = ArrayList<MissileTelegraph>(16)
    val toxicPools = ArrayList<ToxicPool>(16)

    // Input state
    var joyActive = false
    var joyOriginX = 0f
    var joyOriginY = 0f
    var joyCurX = 0f
    var joyCurY = 0f
    var moveDirX = 0f
    var moveDirY = 0f

    // Camera & juice
    var camX = 0f
    var camY = 0f
    var shakeMag = 0f
    var hitStopTimer = 0f
    var alarmFlash = 0f
    var elapsedTime = 0f
    var bossSplashTimer = 0f
    var tutorialTimer = 0f
    var demoMode = false // true when rendered live behind the Main Menu!

    // Progression counters
    var totalEnemies = 0
    var kills = 0
    var cashCollected = 0
    var gemsCollected = 0
    var gotIntel = false
    var paused = false
    var ended = false
    var reviveUsed = false
    var bossChestBonus = ""
    var activeStatusBanner = ""
    var activeStatusTimer = 0f

    var onLevelEnded: ((LevelResult) -> Unit)? = null

    fun startLevel(levelId: Int, isDemoBackground: Boolean = false) {
        demoMode = isDemoBackground
        level = LevelGenerator.generate(levelId)
        val s = SaveManager.state
        val maxHp = s.effectiveMaxHp()
        val sx = (level.playerSpawn.tx + 0.5f) * TILE_SIZE
        val sy = (level.playerSpawn.ty + 0.5f) * TILE_SIZE
        player = PlayerEntity(sx, sy, maxHp, maxHp, s.effectiveStartingShield())

        bullets.clear(); cashNotes.clear(); vfx.clear(); texts.clear()
        telegraphs.clear(); toxicPools.clear()

        joyActive = false; moveDirX = 0f; moveDirY = 0f
        camX = (level.width * 0.5f) * TILE_SIZE
        camY = sy - 140f
        shakeMag = 0f; hitStopTimer = 0f; alarmFlash = 0f
        elapsedTime = 0f; kills = 0; cashCollected = 0; gemsCollected = 0
        gotIntel = false; paused = false; ended = false; reviveUsed = false
        bossChestBonus = ""; activeStatusBanner = ""; activeStatusTimer = 0f
        totalEnemies = level.enemies.size

        level.intelPos?.let { p ->
            level.pickups.add(PickupEntity(PickupType.INTEL, "pickups/intel", (p.tx + 0.5f) * TILE_SIZE, (p.ty + 0.5f) * TILE_SIZE))
        }

        if (!demoMode) {
            bossSplashTimer = if (level.type != "normal") 2.0f else 0f
            tutorialTimer = if (GameData.tutorialTips.containsKey(levelId)) 4.5f else 0f
            if (level.type != "normal") {
                AudioEngine.play("boss_roar")
                AudioEngine.setMusicMode("boss")
            } else {
                AudioEngine.setMusicMode("game")
            }
        }
        rebuildAllCones()
    }

    fun revivePlayer() {
        if (!ended || reviveUsed) return
        reviveUsed = true
        ended = false
        paused = false
        player.hp = player.maxHp
        player.invulnTimer = 2.2f
        player.shield = maxOf(player.shield, 35)
        bullets.forEach { b ->
            if (!b.isPlayerBullet && hypot(b.x - player.x, b.y - player.y) < 260f) b.alive = false
        }
        // Push player clear of any boss or enemy on revive
        resolveActorOverlaps()
        spawnRing(player.x, player.y, 0xFF22C55E.toInt(), 12)
        addText(player.x, player.y - 36f, "REVIVED!", 0xFF4ADE80.toInt(), 1.3f)
        AudioEngine.play("orb")
    }

    fun triggerGrenade() {
        if (ended || paused || player.grenadeCooldown > 0f || player.grenadesLeft <= 0) return
        player.grenadesLeft--
        player.grenadeCooldown = 3.5f
        val target = findNearestVisibleEnemy(420f)
        val angRad = if (target != null) {
            atan2((target.y - player.y).toDouble(), (target.x - player.x).toDouble())
        } else {
            Math.toRadians(player.facingDeg.toDouble())
        }
        player.facingDeg = Math.toDegrees(angRad).toFloat()
        val spd = 490f
        bullets.add(
            BulletEntity(
                player.x, player.y,
                (cos(angRad) * spd).toFloat(), (sin(angRad) * spd).toFloat(),
                damage = 4, life = 0.58f, isPlayerGrenade = true, color = 0xFF22C55E.toInt()
            )
        )
        AudioEngine.play("stab")
    }

    fun triggerSkill() {
        val ch = GameData.characterById(SaveManager.state.selectedCharacter)
        if (ended || paused || ch.skill == "none" || player.skillCooldown > 0f) return
        player.skillCooldown = 11f
        AudioEngine.play("skill")
        when (ch.skill) {
            "shadow_cloak" -> {
                player.shadowCloakTimer = 5f
                showStatus("SHADOW CLOAK (5s)")
                spawnRing(player.x, player.y, 0xFFC084FC.toInt(), 12)
            }
            "double_stab" -> {
                player.doubleStabTimer = 6f
                showStatus("DOUBLE DAMAGE (6s)")
                spawnRing(player.x, player.y, 0xFF22D3EE.toInt(), 12)
            }
            "dodge_roll" -> {
                val rad = Math.toRadians(player.facingDeg.toDouble())
                player.rollTimer = 0.26f
                player.invulnTimer = maxOf(player.invulnTimer, 0.45f)
                player.rollVx = (cos(rad) * 640f).toFloat()
                player.rollVy = (sin(rad) * 640f).toFloat()
                spawnRing(player.x, player.y, 0xFFFBBF24.toInt(), 8)
            }
            "smoke_bomb" -> {
                player.smokeX = player.x
                player.smokeY = player.y
                player.smokeTimer = 6f
                showStatus("SMOKE BOMB (6s)")
                repeat(10) {
                    vfx.add(VfxParticle(player.x, player.y, randRange(-70f, 70f), randRange(-70f, 70f), 1.3f, 1.3f, 44f, 0xFFCBD5E1.toInt(), "vfx/smoke"))
                }
            }
        }
    }

    fun triggerAlly() {
        val allyId = SaveManager.state.selectedAlly
        if (ended || paused || allyId.isEmpty() || player.allyUsed) return
        player.allyUsed = true
        AudioEngine.play("orb")
        when (allyId) {
            "engineer" -> {
                level.doors.filter { it.type == DoorType.LASER }.forEach { it.disabledTimer = 10f }
                level.hazards.filter { it.type == HazardType.CAMERA }.forEach { it.disabledTimer = 10f }
                showStatus("ENGINEER: Lasers & Cams OFF (10s)")
            }
            "support" -> {
                player.hp = (player.hp + 35).coerceAtMost(player.maxHp)
                addText(player.x, player.y - 36f, "+35 HP", 0xFF4ADE80.toInt(), 1.2f)
                showStatus("SUPPORT: +35 HP")
            }
            "demolition" -> {
                explode(player.x, player.y, 200f, 3, hurtsPlayer = false)
                level.props.filter { !it.destroyed && hypot(it.x - player.x, it.y - player.y) < 200f }.forEach { it.destroyed = true }
                showStatus("DEMO: Blast Clear!")
            }
            "recon" -> {
                player.reconRevealTimer = 8f
                showStatus("RECON: All Cones Revealed (8s)")
            }
        }
    }

    private fun showStatus(msg: String) {
        activeStatusBanner = msg
        activeStatusTimer = 2.2f
    }

    fun update(rawDt: Float) {
        if (paused || ended) return
        val dt = rawDt.coerceIn(0.001f, 0.035f)

        if (hitStopTimer > 0f) {
            hitStopTimer -= dt
            shakeMag = maxOf(0f, shakeMag - dt * 32f)
            return
        }

        elapsedTime += dt
        if (bossSplashTimer > 0f) bossSplashTimer -= dt
        if (tutorialTimer > 0f) tutorialTimer -= dt
        if (activeStatusTimer > 0f) activeStatusTimer -= dt
        if (alarmFlash > 0f) alarmFlash = maxOf(0f, alarmFlash - dt * 1.8f)
        shakeMag = maxOf(0f, shakeMag - dt * 34f)

        if (demoMode) {
            // Live animated patrol backdrop behind Main Menu!
            updateEnemies(dt)
            updateVfx(dt)
            camX = (level.width * 0.5f) * TILE_SIZE + sin(elapsedTime * 0.35f) * 35f
            camY = (level.height * 0.45f) * TILE_SIZE + cos(elapsedTime * 0.25f) * 60f
            return
        }

        updatePlayer(dt)
        updateDoorsAndSwitches(dt)
        updateHazards(dt)
        updateEnemies(dt)
        updateDogs(dt)
        resolveActorOverlaps()
        updateBullets(dt)
        updateTelegraphsAndToxic(dt)
        updatePickupsAndChests(dt)
        updateCashNotes(dt)
        updateVfx(dt)

        // Smooth camera follow with subtle look-ahead
        val targetCamX = player.x + moveDirX * 36f
        val targetCamY = player.y + moveDirY * 36f - 45f
        val lerp = (1f - exp((-8.5f * dt).toDouble())).toFloat()
        camX += (targetCamX - camX) * lerp
        camY += (targetCamY - camY) * lerp

        if (level.enemies.all { !it.alive }) {
            finishLevel(victory = true)
        }
    }

    private fun updatePlayer(dt: Float) {
        val p = player
        if (p.invulnTimer > 0f) p.invulnTimer -= dt
        if (p.hitFlash > 0f) p.hitFlash -= dt
        if (p.speedOrbTimer > 0f) p.speedOrbTimer -= dt
        if (p.damageOrbTimer > 0f) p.damageOrbTimer -= dt
        if (p.shieldOrbTimer > 0f) {
            p.shieldOrbTimer -= dt
            if (p.shieldOrbTimer <= 0f) p.shield = minOf(p.shield, SaveManager.state.effectiveStartingShield())
        }
        if (p.shadowCloakTimer > 0f) p.shadowCloakTimer -= dt
        if (p.doubleStabTimer > 0f) p.doubleStabTimer -= dt
        if (p.grenadeCooldown > 0f) p.grenadeCooldown -= dt
        if (p.skillCooldown > 0f) p.skillCooldown -= dt
        if (p.reconRevealTimer > 0f) p.reconRevealTimer -= dt
        if (p.smokeTimer > 0f) p.smokeTimer -= dt
        if (p.stabSlashLife > 0f) p.stabSlashLife -= dt
        if (p.stabRecovery > 0f) p.stabRecovery -= dt
        if (p.gunCooldown > 0f) p.gunCooldown -= dt
        if (p.gunRecoil > 0f) p.gunRecoil = maxOf(0f, p.gunRecoil - dt * 6f)
        if (p.muzzleFlashTimer > 0f) p.muzzleFlashTimer -= dt

        // Dodge roll
        if (p.rollTimer > 0f) {
            p.rollTimer -= dt
            moveWithSlide(p.x, p.y, p.rollVx * dt, p.rollVy * dt, p.radius) { nx, ny -> p.x = nx; p.y = ny }
            p.stridePhase += dt * 18f
            p.moveRatio = 1f
            return
        }

        // Lunge-stab dash (stops cleanly OUTSIDE enemy/boss radius!)
        if (p.stabTimer > 0f) {
            p.stabTimer -= dt
            val dx = p.stabTargetX - p.x
            val dy = p.stabTargetY - p.y
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            val step = minOf(dist, 720f * dt)
            moveWithSlide(p.x, p.y, dx / dist * step, dy / dist * step, p.radius) { nx, ny -> p.x = nx; p.y = ny }
            p.stridePhase += dt * 18f
            p.moveRatio = 1f
            return
        }

        // Smooth responsive velocity interpolation + corner-sliding movement!
        val speedBoost = if (p.speedOrbTimer > 0f) 1.25f else 1f
        val maxSpd = SaveManager.state.effectiveSpeed() * speedBoost * 1.12f
        val targetVx = moveDirX * maxSpd
        val targetVy = moveDirY * maxSpd
        val accel = if (abs(moveDirX) > 0.04f || abs(moveDirY) > 0.04f) 18f else 22f
        val blend = (1f - exp((-accel * dt).toDouble())).toFloat()
        p.vx += (targetVx - p.vx) * blend
        p.vy += (targetVy - p.vy) * blend

        val curSpd = hypot(p.vx, p.vy)
        p.moveRatio = (curSpd / maxSpd).coerceIn(0f, 1f)

        if (curSpd > 6f) {
            moveWithSlide(p.x, p.y, p.vx * dt, p.vy * dt, p.radius) { nx, ny -> p.x = nx; p.y = ny }
            val moveAng = Math.toDegrees(atan2(p.vy.toDouble(), p.vx.toDouble())).toFloat()
            p.facingDeg = turnToward(p.facingDeg, moveAng, dt * 760f)
            p.stridePhase += dt * (8f + p.moveRatio * 10f)
            p.dustTimer -= dt
            if (p.dustTimer <= 0f) {
                p.dustTimer = 0.14f
                vfx.add(VfxParticle(p.x + randRange(-8f, 8f), p.y + randRange(-8f, 8f), -p.vx * 0.12f, -p.vy * 0.12f, 0.25f, 0.25f, 8f, 0x66CBD5E1))
            }
        }

        // Stealth check
        p.inBush = level.bushes.any { hypot(p.x - it.x, p.y - it.y) <= it.radius + 8f }
        p.hiddenBySmoke = p.smokeTimer > 0f && hypot(p.x - p.smokeX, p.y - p.smokeY) <= 135f

        // Pure melee stealth auto-stab (close range takedown).
        // Respects player retreat input so the player NEVER gets magnetized/stuck to a boss while escaping!
        val knifeRange = SaveManager.state.effectiveKnifeRange()
        if (p.stabRecovery <= 0f) {
            val meleeTarget = level.enemies
                .filter { it.alive }
                .map { it to hypot(it.x - p.x, it.y - p.y) }
                .filter { (e, d) ->
                    if (d > knifeRange + e.radius * 0.6f) return@filter false
                    if (!hasLineOfSight(p.x, p.y, e.x, e.y, ignoreGlass = false)) return@filter false
                    // If player is actively steering AWAY from a multi-HP enemy/boss, don't force-lunge back into it!
                    if ((e.isWorldBoss || e.isMiniBoss || e.hp > 1) && hypot(moveDirX, moveDirY) > 0.35f) {
                        val toEx = (e.x - p.x) / d.coerceAtLeast(1f)
                        val toEy = (e.y - p.y) / d.coerceAtLeast(1f)
                        val dot = moveDirX * toEx + moveDirY * toEy
                        if (dot < -0.35f) return@filter false
                    }
                    true
                }
                .minByOrNull { it.second }?.first

            if (meleeTarget != null) {
                performStab(meleeTarget)
            } else {
                val targetDog = level.dogs
                    .filter { it.alive }
                    .firstOrNull { hypot(it.x - p.x, it.y - p.y) <= knifeRange + it.radius * 0.5f }
                if (targetDog != null) {
                    performDogStab(targetDog)
                }
            }
        }
    }

    private fun findNearestVisibleEnemy(maxRange: Float): EnemyEntity? {
        return level.enemies
            .filter { it.alive }
            .map { it to hypot(it.x - player.x, it.y - player.y) }
            .filter { (e, d) -> d <= maxRange + e.radius && hasLineOfSight(player.x, player.y, e.x, e.y, ignoreGlass = true) }
            .minByOrNull { it.second }?.first
    }

    private fun performStab(e: EnemyEntity) {
        val p = player
        val dx = e.x - p.x; val dy = e.y - p.y
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val nx = dx / dist; val ny = dy / dist
        val ang = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        p.facingDeg = ang
        p.stabSlashAngle = ang
        p.stabSlashLife = 0.22f

        val safeGap = e.radius + p.radius + 16f
        val isBossOrTank = e.isWorldBoss || e.isMiniBoss || e.hp > 1

        // Only lunge inward if currently outside safeGap; never pull player into a boss!
        if (dist > safeGap + 6f) {
            p.stabTimer = GameData.stabDashS * 0.7f
            p.stabTargetX = e.x - nx * safeGap
            p.stabTargetY = e.y - ny * safeGap
        } else {
            p.stabTimer = 0f
        }

        applyHitToEnemy(e, isMelee = true, hitFromX = p.x, hitFromY = p.y, baseDmg = if (p.doubleStabTimer > 0f) 2 else 1)

        // If target survived (Boss / multi-HP), push player smoothly away and give clear disengage window!
        if (e.alive && isBossOrTank) {
            p.stabTimer = 0f
            p.stabRecovery = if (p.doubleStabTimer > 0f) 0.38f else 0.55f
            p.vx = -nx * 360f
            p.vy = -ny * 360f
            val bounceDist = 26f
            moveWithSlide(p.x, p.y, -nx * bounceDist, -ny * bounceDist, p.radius) { bx, by -> p.x = bx; p.y = by }
        } else {
            p.stabRecovery = if (p.doubleStabTimer > 0f) GameData.stabRecoveryS * 0.55f else GameData.stabRecoveryS
        }
    }

    private fun applyHitToEnemy(e: EnemyEntity, isMelee: Boolean, hitFromX: Float, hitFromY: Float, baseDmg: Int) {
        val p = player
        val incomingAng = Math.toDegrees(atan2((e.y - hitFromY).toDouble(), (e.x - hitFromX).toDouble())).toFloat()
        val fromFront = abs(angleDiffDeg(e.facingDeg, incomingAng + 180f)) < 64f
        val damageOrb = p.damageOrbTimer > 0f

        // Mech Master front armor rule (weak red core on back unless stunned or damage orb!)
        if (e.isWorldBoss && e.bossId.startsWith("mech_master") && e.bossStunTimer <= 0f && fromFront && !damageOrb) {
            AudioEngine.play("shield_block")
            addText(e.x, e.y - 46f, "ARMOR! HIT BACK", 0xFFFACC15.toInt(), 0.95f)
            shakeMag = maxOf(shakeMag, 3f)
            return
        }

        // Shield / Riot front shield
        if (!e.isWorldBoss && e.def.shieldFront && fromFront && !damageOrb) {
            AudioEngine.play("shield_block")
            addText(e.x, e.y - 36f, "SHIELD! FLANK", 0xFFFACC15.toInt(), 0.9f)
            e.state = EnemyState.ALERT
            e.lastSeenX = p.x; e.lastSeenY = p.y
            return
        }

        // Juggernaut back-armor for first 2 hits
        if (!e.isWorldBoss && e.def.armorBackOnly > 0 && e.backStabsDone < e.def.armorBackOnly && fromFront && !damageOrb) {
            AudioEngine.play("shield_block")
            addText(e.x, e.y - 36f, "ARMOR! FLANK", 0xFFF59E0B.toInt(), 0.9f)
            return
        }

        // Tech Guard energy shield
        if (!e.isWorldBoss && e.energyShield > 0 && !damageOrb) {
            e.energyShield--
            e.shieldRegenTimer = 6f
            AudioEngine.play("shield_block")
            addText(e.x, e.y - 34f, "SHIELD DOWN!", 0xFF38BDF8.toInt(), 0.9f)
            spawnRing(e.x, e.y, 0xFF38BDF8.toInt(), 8)
            return
        }

        val dmg = when {
            damageOrb && !e.isWorldBoss -> e.hp
            damageOrb -> 3
            else -> baseDmg
        }
        e.hp -= dmg
        e.hitFlash = 0.16f
        e.bossLastDamagedAge = 0f
        if (!fromFront) e.backStabsDone++

        if (isMelee) {
            hitStopTimer = 0.032f
            shakeMag = maxOf(shakeMag, if (e.isWorldBoss) 10f else 5.5f)
            AudioEngine.play("stab")
            AudioEngine.vibrate(24L, 130)
        } else {
            shakeMag = maxOf(shakeMag, 2.5f)
            AudioEngine.play("hit")
        }

        addText(e.x, e.y - 32f, if (damageOrb) "CRIT!" else "${dmg * 100}", if (damageOrb) 0xFFFACC15.toInt() else 0xFFEF4444.toInt(), 1.1f)
        vfx.add(VfxParticle(e.x, e.y, 0f, 0f, 0.28f, 0.28f, 46f, 0xFFDC2626.toInt(), "vfx/blood"))
        repeat(5) {
            val a = Random.nextFloat() * 6.283f
            val sp = randRange(70f, 180f)
            vfx.add(VfxParticle(e.x, e.y, cos(a) * sp, sin(a) * sp, 0.22f, 0.22f, 7f, 0xFFEF4444.toInt()))
        }

        if (e.hp <= 0) {
            killEnemy(e)
        } else {
            e.state = EnemyState.ALERT
            e.lastSeenX = p.x; e.lastSeenY = p.y
            e.facingDeg = Math.toDegrees(atan2((p.y - e.y).toDouble(), (p.x - e.x).toDouble())).toFloat()
        }
    }

    private fun performDogStab(d: DogEntity) {
        d.alive = false
        d.deathTimer = 0f
        val p = player
        val ang = Math.toDegrees(atan2((d.y - p.y).toDouble(), (d.x - p.x).toDouble())).toFloat()
        p.stabTimer = GameData.stabDashS * 0.7f
        p.stabRecovery = GameData.stabRecoveryS
        p.stabTargetX = p.x + cos(Math.toRadians(ang.toDouble())).toFloat() * 20f
        p.stabTargetY = p.y + sin(Math.toRadians(ang.toDouble())).toFloat() * 20f
        p.stabSlashAngle = ang
        p.stabSlashLife = 0.2f
        p.facingDeg = ang
        hitStopTimer = 0.025f
        shakeMag = maxOf(shakeMag, 4f)
        AudioEngine.play("stab")
        AudioEngine.vibrate(20L, 100)
        vfx.add(VfxParticle(d.x, d.y, 0f, 0f, 0.28f, 0.28f, 44f, 0xFFDC2626.toInt(), "vfx/blood"))
        addText(d.x, d.y - 26f, "100", 0xFFEF4444.toInt(), 1.0f)
        spawnCashBurst(d.x, d.y, 2, (10 + level.levelId * 0.5f).toInt())
    }

    private fun killEnemy(e: EnemyEntity) {
        e.alive = false
        e.deathTimer = 0f
        e.deathSpin = if (Random.nextBoolean()) 1f else -1f
        kills++
        SaveManager.state.totalKills++
        SaveManager.recordMissionProgress("kills_15", 1)

        if (e.isMiniBoss || e.isWorldBoss) {
            SaveManager.state.totalBosses++
            shakeMag = 16f
            AudioEngine.play("explosion")
            vfx.add(VfxParticle(e.x, e.y, 0f, 0f, 0.45f, 0.45f, 110f, 0xFFF97316.toInt(), "vfx/explosion"))
        } else {
            AudioEngine.play("hit")
        }

        val bills = if (e.isWorldBoss) 14 else if (e.isMiniBoss) 9 else Random.nextInt(3, 7)
        val totalVal = ((12f + level.levelId * 0.6f) * e.def.cashMult * (if (e.isWorldBoss) 8f else if (e.isMiniBoss) 4f else 1f)).toInt()
        spawnCashBurst(e.x, e.y, bills, totalVal)

        val hasFirstAid = level.pickups.any { !it.collected && it.type == PickupType.FIRST_AID }
        val r = Random.nextFloat()
        val drop = when {
            r < 0.08f -> PickupType.HEALTH_ORB to "pickups/health_orb"
            r < 0.12f -> PickupType.SPEED_ORB to "pickups/speed_orb"
            r < 0.15f -> PickupType.SHIELD_ORB to "pickups/shield_orb"
            r < 0.18f -> PickupType.DAMAGE_ORB to "pickups/damage_orb"
            r < 0.20f && !hasFirstAid -> PickupType.FIRST_AID to "pickups/first_aid"
            else -> null
        }
        if (drop != null) level.pickups.add(PickupEntity(drop.first, drop.second, e.x, e.y))
    }

    private fun spawnCashBurst(x: Float, y: Float, count: Int, totalValue: Int) {
        val per = maxOf(2, totalValue / count)
        repeat(count) {
            val a = Random.nextFloat() * 6.283f
            val spd = randRange(90f, 200f)
            cashNotes.add(CashNote(x, y, cos(a) * spd, sin(a) * spd, per))
        }
    }

    /**
     * Prevents player from EVER getting stuck inside a Boss or Enemy, and prevents enemies from stacking!
     */
    private fun resolveActorOverlaps() {
        val p = player
        for (e in level.enemies) {
            if (!e.alive) continue
            val dx = p.x - e.x
            val dy = p.y - e.y
            val dist = hypot(dx, dy)
            val minDist = p.radius + e.radius + 4f
            if (dist < minDist) {
                val nx = if (dist > 0.01f) dx / dist else 0f
                val ny = if (dist > 0.01f) dy / dist else 1f
                val push = (minDist - dist) + 2f
                // Push player cleanly outside boss/enemy body (if wall blocks, try perpendicular)
                val targetX = p.x + nx * push
                val targetY = p.y + ny * push
                if (!collidesWallOrProp(targetX, targetY, p.radius)) {
                    p.x = targetX; p.y = targetY
                } else if (!collidesWallOrProp(p.x - ny * push, p.y + nx * push, p.radius)) {
                    p.x -= ny * push; p.y += nx * push
                } else if (!collidesWallOrProp(p.x + ny * push, p.y - nx * push, p.radius)) {
                    p.x += ny * push; p.y -= nx * push
                } else if (!e.isWorldBoss && !collidesWallOrProp(e.x - nx * push, e.y - ny * push, e.radius)) {
                    e.x -= nx * push; e.y -= ny * push
                }
            }
        }
        // Enemy-to-enemy separation so guards never wedge together
        for (i in level.enemies.indices) {
            val a = level.enemies[i]
            if (!a.alive) continue
            for (j in i + 1 until level.enemies.size) {
                val b = level.enemies[j]
                if (!b.alive) continue
                val dx = b.x - a.x; val dy = b.y - a.y
                val dist = hypot(dx, dy)
                val minD = a.radius + b.radius + 2f
                if (dist > 0.01f && dist < minD) {
                    val push = (minD - dist) * 0.5f
                    val nx = dx / dist; val ny = dy / dist
                    if (!collidesWallOrProp(a.x - nx * push, a.y - ny * push, a.radius)) { a.x -= nx * push; a.y -= ny * push }
                    if (!collidesWallOrProp(b.x + nx * push, b.y + ny * push, b.radius)) { b.x += nx * push; b.y += ny * push }
                }
            }
        }
    }

    private fun updateDoorsAndSwitches(dt: Float) {
        for (sw in level.switches) {
            if (!sw.activated && hypot(player.x - sw.cx, player.y - sw.cy) < 52f) {
                sw.activated = true
                AudioEngine.play("door")
                AudioEngine.vibrate(25L, 120)
                addText(sw.cx, sw.cy - 28f, "UNLOCKED!", 0xFF4ADE80.toInt(), 1.0f)
                level.doors.filter { it.linkedSwitchId == sw.id }.forEach {
                    if (it.type == DoorType.LASER) it.disabledTimer = 999f else it.open = true
                }
                level.hazards.filter { it.type == HazardType.CAMERA }.forEach { it.disabledTimer = 15f }
            }
        }
        for (d in level.doors) {
            if (d.disabledTimer > 0f && d.disabledTimer < 500f) d.disabledTimer -= dt
            if (d.hackerLockTimer > 0f) d.hackerLockTimer -= dt
            when (d.type) {
                DoorType.SLIDING -> {
                    val anyoneNear = hypot(player.x - d.cx, player.y - d.cy) < 92f ||
                        level.enemies.any { it.alive && hypot(it.x - d.cx, it.y - d.cy) < 92f }
                    val target = if (anyoneNear && d.hackerLockTimer <= 0f) 1f else 0f
                    val prev = d.openProgress
                    d.openProgress += (target - d.openProgress) * (dt * 6f).coerceAtMost(1f)
                    if (prev < 0.2f && d.openProgress >= 0.2f) {
                        AudioEngine.play("door")
                        alertNoise(d.cx, d.cy, 220f)
                    }
                }
                DoorType.GLASS -> {
                    if (!d.broken && hypot(player.x - d.cx, player.y - d.cy) < 58f) {
                        d.breakHold += dt
                        if (d.breakHold >= 0.45f) {
                            d.broken = true
                            AudioEngine.play("glass")
                            shakeMag = maxOf(shakeMag, 6f)
                            alertNoise(d.cx, d.cy, 360f)
                            addText(d.cx, d.cy - 28f, "CRASH!", 0xFF7DD3FC.toInt(), 1.0f)
                            repeat(10) {
                                val a = Random.nextFloat() * 6.283f
                                val sp = randRange(80f, 220f)
                                vfx.add(VfxParticle(d.cx, d.cy, cos(a) * sp, sin(a) * sp, 0.35f, 0.35f, 8f, 0xFFBAE6FD.toInt()))
                            }
                        }
                    } else d.breakHold = maxOf(0f, d.breakHold - dt * 2f)
                }
                DoorType.IRON -> {
                    if (!d.open && player.keys > 0 && hypot(player.x - d.cx, player.y - d.cy) < 60f) {
                        player.keys--; d.open = true
                        AudioEngine.play("door")
                        addText(d.cx, d.cy - 28f, "KEY USED", 0xFFFACC15.toInt(), 1.0f)
                    }
                }
                DoorType.LASER -> {
                    if (d.disabledTimer <= 0f && hypot(player.x - d.cx, player.y - d.cy) < 36f && player.rollTimer <= 0f) {
                        damagePlayer(18, "LASER!")
                        AudioEngine.play("alarm")
                        alarmFlash = 1f
                        alertNoise(d.cx, d.cy, 10f * TILE_SIZE)
                    }
                }
                DoorType.GATE -> {}
            }
        }
    }

    private fun updateHazards(dt: Float) {
        for (h in level.hazards) {
            if (h.disabledTimer > 0f) { h.disabledTimer -= dt; continue }
            if (h.alarmCooldown > 0f) h.alarmCooldown -= dt
            h.timer += dt
            if (h.type == HazardType.CAMERA) {
                h.angleDeg = h.baseAngleDeg + sin(h.timer * 1.15f) * h.sweepDeg * 0.5f
                if (!playerIsHidden() && canPointSeePlayer(h.x, h.y, h.angleDeg, 250f, 44f, ignoreGlass = true)) {
                    if (h.alarmCooldown <= 0f) {
                        h.alarmCooldown = 4f
                        AudioEngine.play("alarm")
                        alarmFlash = 1f
                        addText(h.x, h.y - 30f, "ALARM!", 0xFFEF4444.toInt(), 1.1f)
                        alertNoise(player.x, player.y, 10f * TILE_SIZE)
                    }
                }
            } else {
                h.active = (h.timer % 3.2f) >= 2.0f
                if (h.active && hypot(player.x - h.x, player.y - h.y) < 30f && player.rollTimer <= 0f) {
                    damagePlayer(25, "SPIKES!")
                }
            }
        }
    }

    private fun updateEnemies(dt: Float) {
        val showCorpseCheck = level.levelId > 20 && !demoMode
        for (e in level.enemies) {
            if (!e.alive) {
                e.deathTimer += dt
                continue
            }
            if (e.hitFlash > 0f) e.hitFlash -= dt
            if (e.recoil > 0f) e.recoil = maxOf(0f, e.recoil - dt * 6f)
            if (e.staggerTimer > 0f) { e.staggerTimer -= dt; continue }
            if (e.fireCooldown > 0f) e.fireCooldown -= dt
            if (e.pathTimer > 0f) e.pathTimer -= dt

            if (e.def.shieldRegen && e.energyShield == 0) {
                e.shieldRegenTimer -= dt
                if (e.shieldRegenTimer <= 0f) e.energyShield = 1
            }

            if (e.isWorldBoss && !demoMode) {
                updateWorldBoss(e, dt)
                e.rayTick++
                if (e.rayTick % 2 == 0) rebuildCone(e)
                continue
            }

            val effVisionRange = effectiveEnemyVisionRange(e)
            val seesPlayer = !demoMode && !playerIsHidden() &&
                canPointSeePlayer(e.x, e.y, e.facingDeg, effVisionRange, e.def.visionAngle, ignoreGlass = true)

            if (e.def.stealthCloak) {
                val targetA = if (e.state == EnemyState.ALERT) 1f else 0.36f
                e.cloakAlpha += (targetA - e.cloakAlpha) * (dt * 4f).coerceAtMost(1f)
            }

            if (showCorpseCheck && e.state == EnemyState.PATROL) {
                val body = level.enemies.firstOrNull { !it.alive && it.deathTimer < 0.55f && !it.corpseReported && hypot(it.x - e.x, it.y - e.y) < effVisionRange * 0.7f }
                if (body != null && hasLineOfSight(e.x, e.y, body.x, body.y, ignoreGlass = true)) {
                    body.corpseReported = true
                    e.state = EnemyState.SUSPICIOUS
                    e.stateTimer = 0.8f
                    e.lastSeenX = body.x; e.lastSeenY = body.y
                }
            }

            // Stuck detector: if an enemy is trying to move but hasn't moved > 4px in 0.4s, clear path & advance patrol!
            val prevX = e.x; val prevY = e.y

            when (e.state) {
                EnemyState.PATROL -> {
                    e.seenPlayerTime = 0f
                    e.sniperCharge = 0f
                    if (seesPlayer) {
                        e.state = EnemyState.SUSPICIOUS
                        e.stateTimer = if (e.isMiniBoss) 0.45f else 0.75f
                        e.lastSeenX = player.x; e.lastSeenY = player.y
                        e.path.clear()
                    } else if (e.patrol.size > 1) {
                        val (tx, ty) = e.patrol[e.patrolIdx]
                        if (hypot(tx - e.x, ty - e.y) < 20f) {
                            e.patrolIdx = (e.patrolIdx + 1) % e.patrol.size
                            e.path.clear()
                        } else {
                            followSmartPath(e, tx, ty, e.def.speed * e.speedMult * 0.72f, dt)
                        }
                    } else {
                        // Stationary guard sweeps flashlight smoothly!
                        e.facingDeg += sin(elapsedTime * 1.1f + e.x) * 38f * dt
                    }
                }
                EnemyState.SUSPICIOUS -> {
                    val targetAng = Math.toDegrees(atan2((e.lastSeenY - e.y).toDouble(), (e.lastSeenX - e.x).toDouble())).toFloat()
                    e.facingDeg = turnToward(e.facingDeg, targetAng, dt * 280f)
                    if (seesPlayer) {
                        e.lastSeenX = player.x; e.lastSeenY = player.y
                        e.stateTimer -= dt * 1.5f
                    } else {
                        e.stateTimer -= dt * 0.7f
                    }
                    if (e.stateTimer <= 0f) {
                        if (seesPlayer) {
                            e.state = EnemyState.ALERT
                            e.stateTimer = 4.2f
                            // Squad intelligence: alert nearby allies within 3.5 tiles!
                            alertSquadNearby(e)
                        } else {
                            e.state = EnemyState.SEARCH
                            e.stateTimer = 4.0f
                        }
                        e.path.clear()
                    }
                }
                EnemyState.ALERT -> {
                    if (seesPlayer) {
                        e.lastSeenX = player.x; e.lastSeenY = player.y
                        e.seenPlayerTime += dt
                        e.stateTimer = 4.2f
                    } else {
                        e.stateTimer -= dt
                        if (e.stateTimer <= 0f) {
                            e.state = EnemyState.SEARCH
                            e.stateTimer = 4.0f
                            e.path.clear()
                        }
                    }
                    val dx = e.lastSeenX - e.x; val dy = e.lastSeenY - e.y
                    val dist = hypot(dx, dy).coerceAtLeast(1f)

                    if (e.def.hacker) {
                        e.hackerCooldown -= dt
                        if (e.hackerCooldown <= 0f) {
                            e.hackerCooldown = 9f
                            level.doors.filter { it.type == DoorType.SLIDING }.forEach { it.hackerLockTimer = 5f }
                            addText(e.x, e.y - 38f, "DOORS LOCKED!", 0xFFA855F7.toInt(), 0.9f)
                        }
                    }

                    if (e.def.meleeRush) {
                        followSmartPath(e, e.lastSeenX, e.lastSeenY, e.def.speed * e.speedMult, dt)
                        if (dist < e.def.attackRange && e.fireCooldown <= 0f) {
                            e.fireCooldown = 1f / (e.def.fireRate * e.fireRateMult)
                            damagePlayer(e.def.damage, "SLASH!")
                        }
                    } else if (e.def.sniperLaser && seesPlayer) {
                        e.facingDeg = turnToward(e.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 360f)
                        e.sniperCharge += dt
                        if (e.sniperCharge >= 1.0f) {
                            e.sniperCharge = 0f
                            e.fireCooldown = 1f / (e.def.fireRate * e.fireRateMult)
                            AudioEngine.play("sniper")
                            if (hasLineOfSight(e.x, e.y, player.x, player.y, ignoreGlass = true)) {
                                damagePlayer(e.def.damage, "SNIPED!")
                            }
                        }
                    } else {
                        if (!seesPlayer || dist > e.def.attackRange * 0.85f) {
                            followSmartPath(e, e.lastSeenX, e.lastSeenY, e.def.speed * e.speedMult, dt)
                        } else {
                            // Aim smoothly at player when in shooting range
                            val aimAng = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                            e.facingDeg = turnToward(e.facingDeg, aimAng, dt * 380f)
                        }
                        if (seesPlayer && dist <= e.def.attackRange && e.fireCooldown <= 0f) {
                            fireEnemyShot(e)
                            e.fireCooldown = 1f / (e.def.fireRate * e.fireRateMult)
                        }
                    }
                }
                EnemyState.SEARCH -> {
                    e.seenPlayerTime = 0f
                    e.sniperCharge = 0f
                    if (seesPlayer) {
                        e.state = EnemyState.ALERT
                        e.lastSeenX = player.x; e.lastSeenY = player.y
                        e.path.clear()
                    } else {
                        val dist = hypot(e.lastSeenX - e.x, e.lastSeenY - e.y)
                        if (dist > 28f) {
                            followSmartPath(e, e.lastSeenX, e.lastSeenY, e.def.speed * e.speedMult * 0.78f, dt)
                        } else {
                            e.facingDeg += dt * 130f
                            e.stateTimer -= dt
                            if (e.stateTimer <= 0f) {
                                e.state = EnemyState.PATROL
                                e.path.clear()
                            }
                        }
                    }
                }
            }

            val moved = hypot(e.x - prevX, e.y - prevY)
            e.moveRatio = (moved / (e.def.speed * dt).coerceAtLeast(1f)).coerceIn(0f, 1f)
            if (moved > 0.3f) {
                e.stridePhase += dt * (7f + e.moveRatio * 9f)
                e.stuckTimer = 0f
            } else if (e.state != EnemyState.SUSPICIOUS) {
                e.stuckTimer += dt
                if (e.stuckTimer > 0.45f) {
                    e.stuckTimer = 0f
                    e.path.clear()
                    e.pathTimer = 0f
                    if (e.state == EnemyState.PATROL && e.patrol.size > 1) {
                        e.patrolIdx = (e.patrolIdx + 1) % e.patrol.size
                    } else if (e.state == EnemyState.SEARCH) {
                        e.state = EnemyState.PATROL
                    }
                }
            }

            e.rayTick++
            if (e.rayTick % 2 == 0) rebuildCone(e)
        }
    }

    private fun alertSquadNearby(source: EnemyEntity) {
        for (other in level.enemies) {
            if (other === source || !other.alive || other.state == EnemyState.ALERT) continue
            if (hypot(other.x - source.x, other.y - source.y) <= TILE_SIZE * 3.8f) {
                other.state = EnemyState.SUSPICIOUS
                other.stateTimer = 0.55f
                other.lastSeenX = source.lastSeenX
                other.lastSeenY = source.lastSeenY
            }
        }
    }

    /**
     * Grid BFS pathfinder so enemies intelligently navigate AROUND walls/crates and never get stuck!
     */
    private fun followSmartPath(e: EnemyEntity, targetX: Float, targetY: Float, speed: Float, dt: Float) {
        // Direct line check if short & completely clear
        if (hypot(targetX - e.x, targetY - e.y) < TILE_SIZE * 1.6f && hasClearMoveLine(e.x, e.y, targetX, targetY)) {
            val dx = targetX - e.x; val dy = targetY - e.y
            val d = hypot(dx, dy).coerceAtLeast(1f)
            moveWithSlide(e.x, e.y, dx / d * speed * dt, dy / d * speed * dt, e.radius) { nx, ny -> e.x = nx; e.y = ny }
            e.facingDeg = turnToward(e.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 320f)
            return
        }

        if (e.path.isEmpty() || e.pathTimer <= 0f) {
            e.path.clear()
            e.path.addAll(computeGridPath(e.x, e.y, targetX, targetY))
            e.pathTimer = 0.65f
        }

        val wp = e.path.firstOrNull()
        val wx = if (wp != null) (wp.tx + 0.5f) * TILE_SIZE else targetX
        val wy = if (wp != null) (wp.ty + 0.5f) * TILE_SIZE else targetY
        val dx = wx - e.x; val dy = wy - e.y
        val d = hypot(dx, dy)
        if (d < 18f && e.path.isNotEmpty()) {
            e.path.removeAt(0)
        } else if (d > 1f) {
            moveWithSlide(e.x, e.y, dx / d * speed * dt, dy / d * speed * dt, e.radius) { nx, ny -> e.x = nx; e.y = ny }
            e.facingDeg = turnToward(e.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 320f)
        }
    }

    private fun computeGridPath(sx: Float, sy: Float, tx: Float, ty: Float): List<Pt> {
        val w = level.width; val h = level.height
        val start = Pt((sx / TILE_SIZE).toInt().coerceIn(1, w - 2), (sy / TILE_SIZE).toInt().coerceIn(1, h - 2))
        val goal = Pt((tx / TILE_SIZE).toInt().coerceIn(1, w - 2), (ty / TILE_SIZE).toInt().coerceIn(1, h - 2))
        if (start == goal) return emptyList()

        val parent = HashMap<Pt, Pt>()
        val q = ArrayDeque<Pt>()
        q.add(start)
        parent[start] = start
        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        var found = false
        while (q.isNotEmpty()) {
            val cur = q.removeFirst()
            if (cur == goal) { found = true; break }
            for ((dx, dy) in dirs) {
                val nx = cur.tx + dx; val ny = cur.ty + dy
                if (nx !in 1 until w - 1 || ny !in 1 until h - 1) continue
                val np = Pt(nx, ny)
                if (np in parent) continue
                if (level.grid[ny][nx] == 1) continue
                val doorBlocked = level.doors.any { it.tx == nx && it.ty == ny && it.type != DoorType.SLIDING && it.blocksMove() }
                if (doorBlocked) continue
                parent[np] = cur
                q.add(np)
            }
        }
        if (!found) return emptyList()
        val rev = ArrayList<Pt>()
        var c = goal
        while (c != start) {
            rev.add(c)
            c = parent[c] ?: break
        }
        rev.reverse()
        return rev
    }

    private fun hasClearMoveLine(x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
        val d = hypot(x1 - x0, y1 - y0)
        val steps = (d / 20f).toInt().coerceAtLeast(1)
        for (i in 1 until steps) {
            val t = i.toFloat() / steps
            if (collidesWallOrProp(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 18f)) return false
        }
        return true
    }

    private fun updateWorldBoss(e: EnemyEntity, dt: Float) {
        val wb = GameData.worldBosses[level.levelId]
        val hpRatio = e.hp.toFloat() / e.maxHp.toFloat()
        e.bossPhase = when {
            hpRatio > 0.66f -> 1
            hpRatio > 0.33f -> 2
            else -> 3
        }
        e.bossLastDamagedAge += dt
        if (e.bossStunTimer > 0f) {
            e.bossStunTimer -= dt
            return
        }

        val dx = player.x - e.x; val dy = player.y - e.y
        val dist = hypot(dx, dy).coerceAtLeast(1f)
        val angToPlayer = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        val isWarlord = e.bossId.startsWith("warlord") || (e.bossId == "mech_master_omega" && e.bossPhase == 1)
        val isMech = (e.bossId.startsWith("mech_master") && e.bossId != "mech_master_omega") || (e.bossId == "mech_master_omega" && e.bossPhase == 2)
        val isMutant = e.bossId.startsWith("mutant") || (e.bossId == "mech_master_omega" && e.bossPhase == 3)

        if (e.bossCharging) {
            val nx = e.x + e.bossChargeVx * dt
            val ny = e.y + e.bossChargeVy * dt
            if (collidesWallOrProp(nx, ny, e.radius)) {
                e.bossCharging = false
                e.bossStunTimer = 2.6f
                shakeMag = 14f
                AudioEngine.play("explosion")
                addText(e.x, e.y - 52f, "STUNNED!", 0xFFFACC15.toInt(), 1.3f)
            } else {
                e.x = nx; e.y = ny
                e.stridePhase += dt * 16f
                if (hypot(player.x - e.x, player.y - e.y) < e.radius + player.radius + 6f) {
                    damagePlayer(26, "CRUSH!")
                    e.bossCharging = false
                }
            }
            return
        }

        e.facingDeg = turnToward(e.facingDeg, angToPlayer, dt * (if (isMech) 95f else 190f))
        val spd = (wb?.speed ?: 105f) * (1f + (e.bossPhase - 1) * 0.12f)
        if (dist > 155f || isMutant) {
            followSmartPath(e, player.x, player.y, spd, dt)
            e.stridePhase += dt * 10f
            e.moveRatio = 0.8f
        }

        if (isMutant) {
            if (e.bossLastDamagedAge >= 4f && e.hp < e.maxHp) {
                e.bossLastDamagedAge = 1.5f
                e.hp = (e.hp + 1).coerceAtMost(e.maxHp)
                addText(e.x, e.y - 44f, "+REGEN", 0xFF4ADE80.toInt(), 1.0f)
            }
            e.bossToxicTimer -= dt
            if (e.bossToxicTimer <= 0f) {
                e.bossToxicTimer = if (e.enraged) 2.3f else 3.2f
                toxicPools.add(ToxicPool(e.x, e.y, 60f, 6.0f))
            }
            if (dist < e.radius + player.radius + 14f && e.fireCooldown <= 0f) {
                e.fireCooldown = 0.9f
                damagePlayer(wb?.damage ?: 24, "LUNGE!")
            }
        }

        if (isWarlord) {
            if (hpRatio <= 0.66f && !e.bossSummon66) { e.bossSummon66 = true; summonRaiders(e) }
            if (hpRatio <= 0.33f && !e.bossSummon33) { e.bossSummon33 = true; summonRaiders(e) }
        }

        e.bossAttackTimer -= dt
        if (e.bossAttackTimer <= 0f) {
            e.bossWaveIdx++
            when {
                isWarlord -> {
                    val pellets = if (e.enraged) 5 else 3
                    val baseAng = Math.toRadians(e.facingDeg.toDouble())
                    for (i in 0 until pellets) {
                        val spread = (i - pellets / 2) * 0.14
                        bullets.add(BulletEntity(e.x, e.y, (cos(baseAng + spread) * 430f).toFloat(), (sin(baseAng + spread) * 430f).toFloat(), 15, 2.0f, color = 0xFFFB923C.toInt()))
                    }
                    e.recoil = 1f
                    AudioEngine.play("shot")
                    if (e.bossWaveIdx % 2 == 0) telegraphs.add(MissileTelegraph(player.x, player.y, 78f, 1.35f, 1.35f, 24))
                    e.bossAttackTimer = if (e.enraged) 1.15f else 1.55f
                }
                isMech -> {
                    if (e.bossWaveIdx % 3 == 0) {
                        val a = Math.toRadians(angToPlayer.toDouble())
                        e.bossCharging = true
                        e.bossChargeVx = (cos(a) * 500f).toFloat()
                        e.bossChargeVy = (sin(a) * 500f).toFloat()
                        addText(e.x, e.y - 52f, "CHARGE!", 0xFFEF4444.toInt(), 1.15f)
                        e.bossAttackTimer = 2.6f
                    } else {
                        val count = if (e.enraged) 4 else 3
                        repeat(count) {
                            val mx = (player.x + randRange(-130f, 130f)).coerceIn(TILE_SIZE * 1.5f, (level.width - 1.5f) * TILE_SIZE)
                            val my = (player.y + randRange(-130f, 130f)).coerceIn(TILE_SIZE * 1.5f, (level.height - 1.5f) * TILE_SIZE)
                            telegraphs.add(MissileTelegraph(mx, my, 74f, 1.45f, 1.45f, 26))
                        }
                        AudioEngine.play("alarm")
                        e.bossAttackTimer = if (e.enraged) 1.8f else 2.2f
                    }
                }
                else -> e.bossAttackTimer = 1.6f
            }
        }
    }

    private fun summonRaiders(boss: EnemyEntity) {
        val rDef = GameData.enemies["raider"] ?: return
        repeat(2) { idx ->
            val ox = if (idx == 0) -90f else 90f
            val sx = (boss.x + ox).coerceIn(TILE_SIZE * 1.5f, (level.width - 1.5f) * TILE_SIZE)
            val sy = boss.y.coerceIn(TILE_SIZE * 1.5f, (level.height - 1.5f) * TILE_SIZE)
            level.enemies.add(EnemyEntity(rDef, sx, sy, 90f, listOf(sx to sy), rDef.hp, rDef.hp))
            totalEnemies++
            spawnRing(sx, sy, 0xFFEF4444.toInt(), 8)
        }
        addText(boss.x, boss.y - 54f, "REINFORCEMENTS!", 0xFFEF4444.toInt(), 1.1f)
    }

    private fun fireEnemyShot(e: EnemyEntity) {
        val pellets = e.def.pellets.coerceAtLeast(1)
        val baseRad = Math.toRadians(e.facingDeg.toDouble())
        val spd = if (e.def.bulletSpeed > 10f) e.def.bulletSpeed else 420f
        e.recoil = 1f
        repeat(pellets) {
            val spRad = Math.toRadians(randRange(-e.def.spread, e.def.spread).toDouble())
            val a = baseRad + spRad
            val col = when {
                e.def.flamer -> 0xFFF97316.toInt()
                e.def.weapon == "laser" -> 0xFF38BDF8.toInt()
                else -> 0xFFFDE047.toInt()
            }
            bullets.add(
                BulletEntity(
                    e.x + cos(a).toFloat() * 20f,
                    e.y + sin(a).toFloat() * 20f,
                    cos(a).toFloat() * spd,
                    sin(a).toFloat() * spd,
                    e.def.damage,
                    if (e.def.flamer) 0.55f else 1.7f,
                    isFlame = e.def.flamer,
                    color = col
                )
            )
        }
        vfx.add(VfxParticle(e.x + cos(baseRad).toFloat() * 24f, e.y + sin(baseRad).toFloat() * 24f, 0f, 0f, 0.09f, 0.09f, 28f, 0xFFFACC15.toInt(), "vfx/muzzle_flash"))
        AudioEngine.play(if (e.def.weapon == "shotgun") "shotgun" else "shot")
    }

    private fun updateDogs(dt: Float) {
        for (d in level.dogs) {
            if (!d.alive) { d.deathTimer += dt; continue }
            if (d.barkCooldown > 0f) d.barkCooldown -= dt
            if (d.biteCooldown > 0f) d.biteCooldown -= dt
            if (d.alertTimer > 0f) d.alertTimer -= dt

            val dist = hypot(player.x - d.x, player.y - d.y)
            val smellsPlayer = !playerIsHidden() && dist < d.def.smellRadius && hasLineOfSight(d.x, d.y, player.x, player.y, ignoreGlass = false)

            if (smellsPlayer) {
                d.alertTimer = 3f
                if (d.barkCooldown <= 0f) {
                    d.barkCooldown = 2.8f
                    AudioEngine.play("bark")
                    addText(d.x, d.y - 30f, "WOOF!", 0xFFFB923C.toInt(), 0.95f)
                    alertNoise(d.x, d.y, d.def.barkRadius)
                }
                if (d.def.flees) {
                    val dx = d.x - player.x; val dy = d.y - player.y
                    val dl = hypot(dx, dy).coerceAtLeast(1f)
                    d.facingDeg = turnToward(d.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 400f)
                    moveWithSlide(d.x, d.y, dx / dl * d.def.speed * dt, dy / dl * d.def.speed * dt, d.radius) { nx, ny -> d.x = nx; d.y = ny }
                    d.stridePhase += dt * 15f
                } else if (!d.def.stationary) {
                    val dx = player.x - d.x; val dy = player.y - d.y
                    val dl = hypot(dx, dy).coerceAtLeast(1f)
                    d.facingDeg = turnToward(d.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 400f)
                    moveWithSlide(d.x, d.y, dx / dl * d.def.speed * dt, dy / dl * d.def.speed * dt, d.radius) { nx, ny -> d.x = nx; d.y = ny }
                    d.stridePhase += dt * 16f
                    if (dl < 36f && d.biteCooldown <= 0f) {
                        d.biteCooldown = 0.95f
                        damagePlayer(d.def.damage, "BITE!")
                    }
                }
            } else if (!d.def.stationary && d.patrol.size > 1) {
                val (tx, ty) = d.patrol[d.patrolIdx]
                val dx = tx - d.x; val dy = ty - d.y
                val dl = hypot(dx, dy)
                if (dl < 16f) d.patrolIdx = (d.patrolIdx + 1) % d.patrol.size
                else {
                    d.facingDeg = turnToward(d.facingDeg, Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat(), dt * 260f)
                    moveWithSlide(d.x, d.y, dx / dl * d.def.speed * 0.55f * dt, dy / dl * d.def.speed * 0.55f * dt, d.radius) { nx, ny -> d.x = nx; d.y = ny }
                    d.stridePhase += dt * 10f
                }
            }
        }
    }

    private fun updateBullets(dt: Float) {
        val iter = bullets.iterator()
        while (iter.hasNext()) {
            val b = iter.next()
            if (!b.alive) { iter.remove(); continue }
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt

            if (b.isPlayerGrenade) {
                if (b.life <= 0f || collidesWallOrProp(b.x, b.y, 10f)) {
                    explode(b.x, b.y, 175f, 4, hurtsPlayer = false)
                    iter.remove()
                }
                continue
            }

            // Check explosive barrel hit by ANY bullet (player or enemy!)
            val barrel = level.props.firstOrNull { !it.destroyed && it.explosive && hypot(it.x - b.x, it.y - b.y) < it.radius + 10f }
            if (barrel != null) {
                barrel.destroyed = true
                explode(barrel.x, barrel.y, 185f, 3, hurtsPlayer = !b.isPlayerBullet)
                iter.remove()
                continue
            }

            if (b.life <= 0f || collidesBulletWall(b.x, b.y)) {
                vfx.add(VfxParticle(b.x, b.y, 0f, 0f, 0.14f, 0.14f, 10f, b.color))
                iter.remove()
                continue
            }

            if (b.isPlayerBullet) {
                val hitEnemy = level.enemies.firstOrNull { it.alive && hypot(it.x - b.x, it.y - b.y) < it.radius + 8f }
                if (hitEnemy != null) {
                    applyHitToEnemy(hitEnemy, isMelee = false, hitFromX = b.x - b.vx * 0.02f, hitFromY = b.y - b.vy * 0.02f, baseDmg = b.damage)
                    iter.remove()
                    continue
                }
                val hitDog = level.dogs.firstOrNull { it.alive && hypot(it.x - b.x, it.y - b.y) < it.radius + 8f }
                if (hitDog != null) {
                    hitDog.alive = false
                    hitDog.deathTimer = 0f
                    AudioEngine.play("hit")
                    vfx.add(VfxParticle(hitDog.x, hitDog.y, 0f, 0f, 0.25f, 0.25f, 38f, 0xFFDC2626.toInt(), "vfx/blood"))
                    spawnCashBurst(hitDog.x, hitDog.y, 2, 15)
                    iter.remove()
                    continue
                }
            } else {
                if (hypot(b.x - player.x, b.y - player.y) < player.radius + 6f) {
                    damagePlayer(b.damage, "-${b.damage}")
                    iter.remove()
                }
            }
        }
    }

    private fun explode(x: Float, y: Float, radius: Float, dmg: Int, hurtsPlayer: Boolean) {
        shakeMag = 16f
        AudioEngine.play("explosion")
        AudioEngine.vibrate(65L, 220)
        alertNoise(x, y, 480f)
        vfx.add(VfxParticle(x, y, 0f, 0f, 0.45f, 0.45f, radius * 1.15f, 0xFFF97316.toInt(), "vfx/explosion"))
        repeat(10) {
            val a = Random.nextFloat() * 6.283f
            val sp = randRange(70f, 240f)
            vfx.add(VfxParticle(x, y, cos(a) * sp, sin(a) * sp, 0.4f, 0.4f, 12f, 0xFFFACC15.toInt()))
        }
        level.enemies.filter { it.alive && hypot(it.x - x, it.y - y) <= radius }.forEach { e ->
            e.hp -= dmg; e.hitFlash = 0.2f; e.bossLastDamagedAge = 0f
            if (e.hp <= 0) killEnemy(e) else { e.state = EnemyState.ALERT; e.lastSeenX = x; e.lastSeenY = y }
        }
        level.dogs.filter { it.alive && hypot(it.x - x, it.y - y) <= radius }.forEach { it.alive = false; it.deathTimer = 0f }
        level.props.filter { !it.destroyed && it.explosive && hypot(it.x - x, it.y - y) <= radius }.forEach { b ->
            b.destroyed = true; explode(b.x, b.y, radius * 0.9f, dmg, hurtsPlayer)
        }
        if (hurtsPlayer && hypot(player.x - x, player.y - y) <= radius * 0.85f) damagePlayer(30, "BOOM!")
    }

    private fun updateTelegraphsAndToxic(dt: Float) {
        val ti = telegraphs.iterator()
        while (ti.hasNext()) {
            val t = ti.next()
            t.timer -= dt
            if (t.timer <= 0f) {
                AudioEngine.play("explosion")
                shakeMag = maxOf(shakeMag, 10f)
                vfx.add(VfxParticle(t.x, t.y, 0f, 0f, 0.42f, 0.42f, t.radius * 1.4f, 0xFFF97316.toInt(), "vfx/explosion"))
                if (hypot(player.x - t.x, player.y - t.y) <= t.radius && player.rollTimer <= 0f) damagePlayer(t.damage, "BLAST!")
                ti.remove()
            }
        }
        val pi = toxicPools.iterator()
        while (pi.hasNext()) {
            val pool = pi.next()
            pool.life -= dt
            if (pool.life <= 0f) { pi.remove(); continue }
            if (hypot(player.x - pool.x, player.y - pool.y) <= pool.radius && player.invulnTimer <= 0f) damagePlayer(10, "TOXIC!")
        }
    }

    private fun updatePickupsAndChests(dt: Float) {
        for (pk in level.pickups) {
            if (pk.collected) continue
            pk.bobPhase += dt * 4f
            if (hypot(player.x - pk.x, player.y - pk.y) < 46f) {
                pk.collected = true
                AudioEngine.play("orb")
                when (pk.type) {
                    PickupType.FIRST_AID -> { player.hp = (player.hp + 40).coerceAtMost(player.maxHp); addText(pk.x, pk.y - 24f, "+40 HP", 0xFF4ADE80.toInt(), 1.1f) }
                    PickupType.HEALTH_ORB -> { player.hp = (player.hp + 15).coerceAtMost(player.maxHp); addText(pk.x, pk.y - 24f, "+15 HP", 0xFF4ADE80.toInt(), 1.0f) }
                    PickupType.SPEED_ORB -> { player.speedOrbTimer = 8f; addText(pk.x, pk.y - 24f, "+25% SPD", 0xFF38BDF8.toInt(), 1.05f) }
                    PickupType.SHIELD_ORB -> { player.shield += 40; player.shieldOrbTimer = 10f; addText(pk.x, pk.y - 24f, "+40 SHIELD", 0xFF60A5FA.toInt(), 1.05f) }
                    PickupType.DAMAGE_ORB -> { player.damageOrbTimer = 10f; addText(pk.x, pk.y - 24f, "POWER UP!", 0xFFFACC15.toInt(), 1.15f) }
                    PickupType.KEY -> { player.keys++; addText(pk.x, pk.y - 24f, "KEY!", 0xFFFACC15.toInt(), 1.1f) }
                    PickupType.INTEL -> {
                        gotIntel = true; SaveManager.state.totalIntel++; SaveManager.recordMissionProgress("intel_2", 1)
                        addText(pk.x, pk.y - 24f, "INTEL!", 0xFF38BDF8.toInt(), 1.2f)
                    }
                    else -> { cashCollected += maxOf(10, pk.value); addText(pk.x, pk.y - 24f, "+$${pk.value}", 0xFF4ADE80.toInt(), 1.0f) }
                }
            }
        }
        for (ch in level.chests) {
            if (ch.opened) continue
            if (hypot(player.x - ch.x, player.y - ch.y) < 62f) {
                ch.openProgress += dt
                if (ch.openProgress >= 0.85f) {
                    ch.opened = true
                    SaveManager.state.totalChests++
                    val cDef = GameData.chests[ch.tier] ?: GameData.chests.values.first()
                    val cVal = Random.nextInt(cDef.cashMin, cDef.cashMax + 1)
                    val gVal = Random.nextInt(cDef.gemsMin, cDef.gemsMax + 1)
                    cashCollected += cVal; gemsCollected += gVal
                    AudioEngine.play("chest"); AudioEngine.vibrate(40L, 160)
                    spawnRing(ch.x, ch.y, 0xFFFACC15.toInt(), 12)
                    addText(ch.x, ch.y - 34f, "+$$cVal" + if (gVal > 0) " +${gVal}G" else "", 0xFFFACC15.toInt(), 1.2f)
                }
            } else ch.openProgress = maxOf(0f, ch.openProgress - dt * 1.5f)
        }
    }

    private fun updateCashNotes(dt: Float) {
        val magnet = SaveManager.state.effectiveMagnetRange()
        val iter = cashNotes.iterator()
        while (iter.hasNext()) {
            val n = iter.next()
            n.age += dt
            if (n.age < 0.35f) {
                n.x += n.vx * dt; n.y += n.vy * dt
                n.vx *= (1f - dt * 5f); n.vy *= (1f - dt * 5f)
            } else {
                val dx = player.x - n.x; val dy = player.y - n.y
                val d = hypot(dx, dy).coerceAtLeast(1f)
                if (d < magnet + 280f) {
                    val spd = 620f + n.age * 180f
                    n.x += dx / d * spd * dt; n.y += dy / d * spd * dt
                }
                if (d < 30f) {
                    cashCollected += n.amount
                    AudioEngine.play("cash")
                    iter.remove()
                }
            }
        }
    }

    private fun updateVfx(dt: Float) {
        val vi = vfx.iterator()
        while (vi.hasNext()) {
            val p = vi.next()
            p.life -= dt; p.x += p.vx * dt; p.y += p.vy * dt
            if (p.life <= 0f) vi.remove()
        }
        val ti = texts.iterator()
        while (ti.hasNext()) {
            val t = ti.next()
            t.life -= dt; t.y -= 44f * dt
            if (t.life <= 0f) ti.remove()
        }
    }

    private fun damagePlayer(amount: Int, label: String) {
        val p = player
        if (p.invulnTimer > 0f || ended) return
        p.invulnTimer = GameData.hitInvulnS
        p.hitFlash = 0.2f
        p.damageTaken += amount
        shakeMag = maxOf(shakeMag, 8f)
        AudioEngine.play("hit"); AudioEngine.vibrate(40L, 180)
        addText(p.x, p.y - 34f, label, 0xFFEF4444.toInt(), 1.1f)

        var rem = amount
        if (p.shield > 0) {
            val absorbed = minOf(p.shield, rem)
            p.shield -= absorbed; rem -= absorbed
        }
        p.hp = (p.hp - rem).coerceAtLeast(0)
        if (p.hp <= 0) finishLevel(victory = false)
    }

    private fun finishLevel(victory: Boolean) {
        if (ended) return
        ended = true
        val s = SaveManager.state
        var stars = 0
        var totalCash = cashCollected
        var totalGems = gemsCollected
        val noDmg = player.damageTaken == 0

        if (victory) {
            stars = 1
            if (noDmg || elapsedTime <= level.timeLimitS) stars++
            if (gotIntel) stars++
            totalCash += 50 + stars * 25 + level.levelId * 8
            if (level.type == "worldboss") {
                totalGems += GameData.worldBosses[level.levelId]?.gems ?: 50
                bossChestBonus = "Epic Boss Chest!"
            } else if (level.type == "miniboss") {
                totalGems += 10
                bossChestBonus = "Mini-Boss Chest!"
            }
            s.cash += totalCash; s.gems += totalGems
            s.highestUnlocked = maxOf(s.highestUnlocked, (level.levelId + 1).coerceAtMost(GameData.formulas.totalLevels))
            s.levelStars[level.levelId] = maxOf(s.levelStars[level.levelId] ?: 0, stars)
            if (noDmg) s.totalNoDamage++
            SaveManager.recordMissionProgress("levels_3", 1)
            AudioEngine.play("victory")
        } else {
            s.cash += cashCollected / 2
            AudioEngine.play("fail")
        }
        SaveManager.save(context)
        AudioEngine.setMusicMode("menu")

        onLevelEnded?.invoke(
            LevelResult(
                level.levelId, victory, stars,
                if (victory) totalCash else cashCollected / 2,
                totalGems, kills, totalEnemies, elapsedTime, noDmg, gotIntel,
                bossChestBonus, level.type != "normal"
            )
        )
    }

    private fun alertNoise(x: Float, y: Float, radius: Float) {
        for (e in level.enemies) {
            if (!e.alive || e.isWorldBoss) continue
            if (hypot(e.x - x, e.y - y) <= radius) {
                if (e.state == EnemyState.PATROL) { e.state = EnemyState.SUSPICIOUS; e.stateTimer = 0.55f }
                e.lastSeenX = x; e.lastSeenY = y
            }
        }
    }

    private fun playerIsHidden(): Boolean = player.shadowCloakTimer > 0f || player.hiddenBySmoke

    private fun effectiveEnemyVisionRange(e: EnemyEntity): Float {
        val base = e.def.visionRange * e.visionMult * 0.92f
        return if (player.inBush) base * 0.4f else base
    }

    private fun canPointSeePlayer(ox: Float, oy: Float, facingDeg: Float, range: Float, coneDeg: Float, ignoreGlass: Boolean): Boolean {
        val dx = player.x - ox; val dy = player.y - oy
        val d = hypot(dx, dy)
        if (d > range) return false
        val angToP = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (abs(angleDiffDeg(facingDeg, angToP)) > coneDeg * 0.5f) return false
        return hasLineOfSight(ox, oy, player.x, player.y, ignoreGlass)
    }

    private fun hasLineOfSight(x0: Float, y0: Float, x1: Float, y1: Float, ignoreGlass: Boolean): Boolean {
        val dist = hypot(x1 - x0, y1 - y0)
        val steps = (dist / 16f).toInt().coerceAtLeast(1)
        for (i in 1 until steps) {
            val t = i.toFloat() / steps
            if (blocksVision(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, ignoreGlass)) return false
        }
        return true
    }

    private fun blocksVision(x: Float, y: Float, ignoreGlass: Boolean): Boolean {
        val tx = (x / TILE_SIZE).toInt(); val ty = (y / TILE_SIZE).toInt()
        if (tx !in 0 until level.width || ty !in 0 until level.height) return true
        if (level.grid[ty][tx] == 1) return true
        for (d in level.doors) {
            if (abs(x - d.cx) < TILE_SIZE * 0.46f && abs(y - d.cy) < TILE_SIZE * 0.46f) {
                if (d.type == DoorType.GLASS && ignoreGlass) continue
                if (d.blocksVision()) return true
            }
        }
        for (pr in level.props) {
            if (!pr.destroyed && pr.blocksVision && hypot(x - pr.x, y - pr.y) < pr.radius) return true
        }
        return false
    }

    private fun rebuildAllCones() { level.enemies.forEach { rebuildCone(it) } }

    private fun rebuildCone(e: EnemyEntity) {
        if (!e.alive || e.isWorldBoss) { e.cachedConeCount = 0; return }
        val rays = if (SaveManager.state.graphicsQuality == 0) 14 else 22
        val range = e.def.visionRange * e.visionMult * 0.92f
        val half = e.def.visionAngle * 0.5f
        if (e.cachedConePts.size < (rays + 2) * 2) e.cachedConePts = FloatArray((rays + 2) * 2)
        e.cachedConePts[0] = e.x; e.cachedConePts[1] = e.y
        var idx = 2
        for (i in 0..rays) {
            val a = Math.toRadians((e.facingDeg - half + (e.def.visionAngle * i / rays)).toDouble())
            val cosA = cos(a).toFloat(); val sinA = sin(a).toFloat()
            var d = 14f
            while (d < range) {
                if (blocksVision(e.x + cosA * d, e.y + sinA * d, ignoreGlass = true)) break
                d += 14f
            }
            e.cachedConePts[idx++] = e.x + cosA * minOf(d, range)
            e.cachedConePts[idx++] = e.y + sinA * minOf(d, range)
        }
        e.cachedConeCount = rays + 2
    }

    private fun collidesBulletWall(x: Float, y: Float): Boolean {
        val tx = (x / TILE_SIZE).toInt(); val ty = (y / TILE_SIZE).toInt()
        if (tx !in 0 until level.width || ty !in 0 until level.height) return true
        if (level.grid[ty][tx] == 1) return true
        for (d in level.doors) {
            if (d.blocksMove() && abs(x - d.cx) < TILE_SIZE * 0.42f && abs(y - d.cy) < TILE_SIZE * 0.42f) return true
        }
        for (pr in level.props) {
            if (!pr.destroyed && pr.blocksVision && hypot(x - pr.x, y - pr.y) < pr.radius * 0.85f) return true
        }
        return false
    }

    private fun collidesWallOrProp(x: Float, y: Float, r: Float): Boolean {
        val minTx = ((x - r) / TILE_SIZE).toInt()
        val maxTx = ((x + r) / TILE_SIZE).toInt()
        val minTy = ((y - r) / TILE_SIZE).toInt()
        val maxTy = ((y + r) / TILE_SIZE).toInt()
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                if (tx !in 0 until level.width || ty !in 0 until level.height) return true
                if (level.grid[ty][tx] == 1) {
                    // Accurate circle-vs-tile-AABB check for buttery corner sliding!
                    val rx = tx * TILE_SIZE; val ry = ty * TILE_SIZE
                    val cx = x.coerceIn(rx, rx + TILE_SIZE)
                    val cy = y.coerceIn(ry, ry + TILE_SIZE)
                    if (hypot(x - cx, y - cy) < r) return true
                }
            }
        }
        for (d in level.doors) {
            if (d.blocksMove() && abs(x - d.cx) < TILE_SIZE * 0.42f + r * 0.6f && abs(y - d.cy) < TILE_SIZE * 0.42f + r * 0.6f) return true
        }
        for (pr in level.props) {
            if (!pr.destroyed && hypot(x - pr.x, y - pr.y) < pr.radius + r * 0.72f) return true
        }
        return false
    }

    /**
     * Smooth corner-sliding movement: tries X and Y independently, plus nudges smoothly around crate corners!
     */
    private inline fun moveWithSlide(x: Float, y: Float, dx: Float, dy: Float, r: Float, apply: (Float, Float) -> Unit) {
        var nx = x; var ny = y
        if (!collidesWallOrProp(nx + dx, ny, r)) {
            nx += dx
        } else if (abs(dx) > 0.1f) {
            val nudge = abs(dx) * 0.65f
            if (!collidesWallOrProp(nx + dx, ny - nudge, r)) { nx += dx; ny -= nudge }
            else if (!collidesWallOrProp(nx + dx, ny + nudge, r)) { nx += dx; ny += nudge }
        }
        if (!collidesWallOrProp(nx, ny + dy, r)) {
            ny += dy
        } else if (abs(dy) > 0.1f) {
            val nudge = abs(dy) * 0.65f
            if (!collidesWallOrProp(nx - nudge, ny + dy, r)) { nx -= nudge; ny += dy }
            else if (!collidesWallOrProp(nx + nudge, ny + dy, r)) { nx += nudge; ny += dy }
        }
        apply(nx, ny)
    }

    private fun angleDiffDeg(a: Float, b: Float): Float {
        var d = (b - a) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    private fun turnToward(cur: Float, target: Float, maxDelta: Float): Float {
        val diff = angleDiffDeg(cur, target)
        return cur + diff.coerceIn(-maxDelta, maxDelta)
    }

    private fun spawnRing(x: Float, y: Float, color: Int, count: Int) {
        repeat(count) { i ->
            val a = 6.283f * i / count
            vfx.add(VfxParticle(x, y, cos(a) * 140f, sin(a) * 140f, 0.3f, 0.3f, 7f, color))
        }
    }

    private fun addText(x: Float, y: Float, msg: String, color: Int, scale: Float = 1f) {
        texts.add(FloatingText(x, y, msg, color, 0.78f, scale))
    }

    private fun randRange(a: Float, b: Float): Float = a + Random.nextFloat() * (b - a)
}
