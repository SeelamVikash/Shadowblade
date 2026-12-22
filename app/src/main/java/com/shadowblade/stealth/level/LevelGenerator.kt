package com.shadowblade.stealth.level

import com.shadowblade.stealth.core.EnemyDef
import com.shadowblade.stealth.core.GameData
import com.shadowblade.stealth.game.*
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

object LevelGenerator {

    fun generate(levelId: Int): GeneratedLevel {
        val lvl = levelId.coerceIn(1, GameData.formulas.totalLevels)
        val world = GameData.worldForLevel(lvl)
        val isWorldBoss = GameData.isWorldBossLevel(lvl)
        val isMiniBoss = !isWorldBoss && GameData.isBossLevel(lvl)
        val type = when {
            isWorldBoss -> "worldboss"
            isMiniBoss -> "miniboss"
            else -> "normal"
        }

        for (attempt in 0 until 8) {
            val rng = Random(lvl * 7919L + attempt * 131L)
            val gl = buildInternal(lvl, world, type, rng)
            if (validate(gl)) return gl
        }
        return buildInternal(lvl, world, type, Random(lvl * 7919L), safeFallback = true)
    }

    private fun buildInternal(
        lvl: Int,
        world: com.shadowblade.stealth.core.WorldDef,
        type: String,
        rng: Random,
        safeFallback: Boolean = false
    ): GeneratedLevel {
        // Compact, action-packed arenas so multiple enemies & sweeping flashlight cones are on screen immediately!
        val w = if (type == "worldboss") 12 else 10
        val h = if (type == "worldboss") 18 else (16 + (lvl % 3))
        val grid = Array(h) { IntArray(w) }
        val variant = Array(h) { IntArray(w) }

        for (y in 0 until h) {
            for (x in 0 until w) {
                grid[y][x] = if (x == 0 || y == 0 || x == w - 1 || y == h - 1) 1 else 0
                variant[y][x] = (x * 7 + y * 13 + rng.nextInt(4)) % 4
            }
        }

        val spawn = Pt(w / 2, h - 2)
        val doors = mutableListOf<DoorEntity>()
        val switches = mutableListOf<SwitchEntity>()
        val props = mutableListOf<PropEntity>()
        val bushes = mutableListOf<BushEntity>()
        val chests = mutableListOf<ChestEntity>()
        val pickups = mutableListOf<PickupEntity>()
        val hazards = mutableListOf<HazardEntity>()
        val enemies = mutableListOf<EnemyEntity>()
        val dogs = mutableListOf<DogEntity>()

        fun putBlock(x: Int, y: Int, blockType: Int = 0) {
            if (x in 1 until w - 1 && y in 1 until h - 1) {
                if (abs(x - spawn.tx) <= 1 && abs(y - spawn.ty) <= 1) return
                grid[y][x] = 1
                variant[y][x] = blockType
            }
        }

        fun putCluster(x0: Int, y0: Int, cw: Int, ch: Int, blockType: Int = 0) {
            for (dy in 0 until ch) for (dx in 0 until cw) putBlock(x0 + dx, y0 + dy, (blockType + dx + dy) % 4)
        }

        if (type == "worldboss") {
            // Compact Boss Arena with 4 tactical 2x2 wooden crate cover pillars (ideal for dodging & Mech Master wall-stun)
            putCluster(2, 4, 2, 2, 0)
            putCluster(w - 4, 4, 2, 2, 1)
            putCluster(2, h - 7, 2, 2, 2)
            putCluster(w - 4, h - 7, 2, 2, 3)

            props.add(PropEntity("props/barrel_red", 2.5f * TILE_SIZE, (h / 2f) * TILE_SIZE, 22f, false, explosive = true, hp = 1))
            props.add(PropEntity("props/barrel_red", (w - 2.5f) * TILE_SIZE, (h / 2f) * TILE_SIZE, 22f, false, explosive = true, hp = 1))
            pickups.add(PickupEntity(PickupType.FIRST_AID, "pickups/first_aid", 1.8f * TILE_SIZE, (h - 3.5f) * TILE_SIZE))
            pickups.add(PickupEntity(PickupType.SPEED_ORB, "pickups/speed_orb", (w - 1.8f) * TILE_SIZE, (h - 3.5f) * TILE_SIZE))
            chests.add(ChestEntity("epic", "props/chest_epic", (w / 2f) * TILE_SIZE, 2.0f * TILE_SIZE))

            val wb = GameData.worldBosses[lvl] ?: GameData.worldBosses.values.first()
            val baseDef = GameData.enemies["commando"] ?: GameData.enemies.values.first()
            val bossX = (w / 2f) * TILE_SIZE
            val bossY = 5.5f * TILE_SIZE
            enemies.add(
                EnemyEntity(
                    def = baseDef, x = bossX, y = bossY, facingDeg = 90f,
                    patrol = listOf(bossX to bossY),
                    hp = wb.hp, maxHp = wb.hp, isWorldBoss = true,
                    bossId = wb.id, bossName = wb.name, bossSprite = wb.sprite,
                    enraged = wb.enraged,
                    fireRateMult = if (wb.enraged) 1.35f else 1.0f,
                    speedMult = wb.speed / baseDef.speed, visionMult = 1.3f
                )
            )
            return GeneratedLevel(
                lvl, world, w, h, type, grid, variant, spawn,
                enemies, dogs, doors, switches, props, bushes, chests, pickups, hazards,
                intelPos = Pt(w - 2, 2), timeLimitS = 140f,
                bossTitle = wb.name, bossSubtitle = wb.desc
            )
        }

        // Stylish Hunter-Assassin-inspired clustered crate islands with clean 2-tile-wide flanking corridors!
        val archetype = if (safeFallback) 0 else (lvl % 5)
        if (!safeFallback) {
            when (archetype) {
                0 -> {
                    // Classic asymmetric crate islands (matches reference layout!)
                    putCluster(3, 2, 2, 2, 0)
                    putCluster(1, 5, 2, 2, 1)
                    putCluster(5, 6, 2, 2, 2)
                    putCluster(7, 4, 2, 2, 3)
                    putCluster(4, 10, 2, 3, 1)
                    putCluster(1, 11, 2, 2, 0)
                    putCluster(7, 10, 2, 2, 2)
                }
                1 -> {
                    // Twin parallel cover lanes with center cross-alley
                    putCluster(2, 3, 2, 3, 0)
                    putCluster(6, 3, 2, 3, 2)
                    putCluster(4, 7, 2, 2, 1)
                    putCluster(2, 11, 2, 2, 3)
                    putCluster(6, 11, 2, 2, 0)
                }
                2 -> {
                    // Staggered S-curve warehouse stacks
                    putCluster(1, 3, 3, 2, 1)
                    putCluster(5, 5, 3, 2, 0)
                    putCluster(2, 8, 3, 2, 2)
                    putCluster(5, 11, 3, 2, 3)
                }
                3 -> {
                    // Central command block with outer sneaking loop
                    putCluster(3, 4, 4, 2, 0)
                    putCluster(1, 8, 2, 3, 1)
                    putCluster(7, 8, 2, 3, 2)
                    putCluster(4, 9, 2, 2, 3)
                }
                else -> {
                    // Checkerboard pillar arena (fast sightline dodging)
                    putCluster(2, 3, 2, 2, 0)
                    putCluster(6, 3, 2, 2, 1)
                    putCluster(4, 6, 2, 2, 2)
                    putCluster(2, 9, 2, 2, 3)
                    putCluster(6, 9, 2, 2, 0)
                    putCluster(4, 12, 2, 1, 1)
                }
            }
        } else {
            putCluster(2, 5, 2, 2, 0)
            putCluster(6, 9, 2, 2, 1)
        }

        // Doors tailored to progression (never trap enemies in dead ends)
        var doorId = 1
        fun addDoor(dType: DoorType, tx: Int, ty: Int, linkedSwitch: Int = -1) {
            if (tx in 2 until w - 2 && ty in 3 until h - 4) {
                grid[ty][tx] = 0
                doors.add(DoorEntity(doorId++, dType, tx, ty, true, linkedSwitchId = linkedSwitch))
            }
        }
        if (lvl == 4) {
            val sw = SwitchEntity(1, 2, h - 4, isTerminal = false)
            if (grid[sw.ty][sw.tx] == 0) switches.add(sw)
            addDoor(DoorType.IRON, w / 2, h / 2, linkedSwitch = 1)
            pickups.add(PickupEntity(PickupType.KEY, "pickups/key", (w - 2.5f) * TILE_SIZE, (h - 3.5f) * TILE_SIZE))
        } else if (lvl == 7) {
            addDoor(DoorType.GLASS, w / 2, h / 2)
        } else if (lvl == 8) {
            addDoor(DoorType.SLIDING, w / 2, h / 2)
        } else if (lvl >= 14 && lvl % 3 == 0 && !safeFallback) {
            val dt = when ((lvl / 3) % 3) {
                0 -> DoorType.GLASS
                1 -> DoorType.SLIDING
                else -> DoorType.LASER
            }
            val sw = if (dt == DoorType.LASER) SwitchEntity(1, 1, h - 4, isTerminal = true) else null
            if (sw != null && grid[sw.ty][sw.tx] == 0) switches.add(sw)
            addDoor(dt, w / 2, h / 2, sw?.id ?: -1)
        }

        val distMap = bfsDistances(grid, w, h, spawn)
        val openFar = mutableListOf<Pt>()
        val openMid = mutableListOf<Pt>()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val d = distMap[y][x]
                if (grid[y][x] == 0 && d >= 0 && doors.none { it.tx == x && it.ty == y }) {
                    if (d >= 4) openFar.add(Pt(x, y))
                    else if (d >= 2) openMid.add(Pt(x, y))
                }
            }
        }
        openFar.shuffle(rng)
        openMid.shuffle(rng)

        val usedTiles = mutableSetOf<Pt>(spawn)
        doors.forEach { usedTiles.add(Pt(it.tx, it.ty)) }
        switches.forEach { usedTiles.add(Pt(it.tx, it.ty)) }

        fun takeFree(pool: List<Pt>, minSpacing: Float = 0f, existing: List<Pt> = emptyList()): Pt? {
            for (p in pool) {
                if (p in usedTiles) continue
                if (minSpacing > 0f && existing.any { hypot((it.tx - p.tx).toFloat(), (it.ty - p.ty).toFloat()) < minSpacing }) continue
                usedTiles.add(p)
                return p
            }
            return pool.firstOrNull { it !in usedTiles }?.also { usedTiles.add(it) }
        }

        // Explosive red barrels (great with player shooting!)
        val barrelCount = if (lvl >= 3) 2 else 1
        for (i in 0 until barrelCount) {
            val pt = takeFree(openFar) ?: break
            props.add(PropEntity("props/barrel_red", (pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE, 22f, false, explosive = true, hp = 1))
        }

        // Bushes for stealth
        val bushCount = 2
        for (i in 0 until bushCount) {
            val pt = takeFree(openMid + openFar) ?: break
            bushes.add(BushEntity((pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE, sprite = bushSpriteForWorld(world.id)))
        }

        // Hazards from L20+
        if (lvl >= 20 && !safeFallback) {
            val hzCount = (lvl / 25).coerceIn(1, 3)
            for (i in 0 until hzCount) {
                val pt = takeFree(openFar) ?: break
                if (i % 2 == 0) hazards.add(HazardEntity(HazardType.CAMERA, (pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE, 90f, 90f, 80f, timer = i * 1.1f))
                else hazards.add(HazardEntity(HazardType.SPIKE, (pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE, timer = i * 0.9f))
            }
        }

        // Chests
        if (lvl == 9 || type == "miniboss" || lvl % 3 == 0) {
            val pt = takeFree(openFar)
            if (pt != null) {
                val tier = when {
                    type == "miniboss" -> "epic"
                    lvl >= 120 -> "rare"
                    lvl >= 60 -> "treasure"
                    lvl >= 30 -> "supply"
                    lvl >= 15 -> "metal"
                    else -> "wooden"
                }
                val cDef = GameData.chests[tier] ?: GameData.chests.values.first()
                chests.add(ChestEntity(tier, cDef.sprite, (pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE))
            }
        }

        val intelPt = takeFree(openFar)

        // Pickups
        val isBreather = (lvl % 6 == 5)
        val pkCount = if (lvl == 5 || isBreather) 2 else 1
        val pkPool = listOf(
            PickupType.HEALTH_ORB to "pickups/health_orb",
            PickupType.SPEED_ORB to "pickups/speed_orb",
            PickupType.DAMAGE_ORB to "pickups/damage_orb",
            PickupType.SHIELD_ORB to "pickups/shield_orb",
            PickupType.FIRST_AID to "pickups/first_aid"
        )
        for (i in 0 until pkCount) {
            val pt = takeFree(openMid + openFar) ?: break
            val (ptType, ptSprite) = pkPool[(lvl + i) % pkPool.size]
            pickups.add(PickupEntity(ptType, ptSprite, (pt.tx + 0.5f) * TILE_SIZE, (pt.ty + 0.5f) * TILE_SIZE))
        }

        // Enemies — spread cleanly across the compact arena so there's constant action!
        val unlockedPool = GameData.enemies.values.filter { it.introLevel <= lvl }
        val fireMult = GameData.enemyFireRateMult(lvl)
        val speedMult = GameData.enemySpeedMult(lvl)
        val visionMult = GameData.enemyVisionMult(lvl)
        var bossTitle = ""
        var bossSubtitle = ""
        val placedEnemyPts = mutableListOf<Pt>()

        if (type == "miniboss") {
            val tier = GameData.miniBossTiers.firstOrNull { lvl in it.minLevel..it.maxLevel } ?: GameData.miniBossTiers.last()
            val bossTypeId = tier.pool[(lvl / 6) % tier.pool.size]
            val bDef = GameData.enemies[bossTypeId] ?: GameData.enemies.values.first()
            val bPt = takeFree(openFar, 2f, placedEnemyPts) ?: Pt(w / 2, 4)
            placedEnemyPts.add(bPt)
            val bossHp = (bDef.hp * (4 + lvl / 40)).coerceIn(5, 16)
            val bx = (bPt.tx + 0.5f) * TILE_SIZE; val by = (bPt.ty + 0.5f) * TILE_SIZE
            enemies.add(
                EnemyEntity(
                    def = bDef, x = bx, y = by, facingDeg = 90f, patrol = makeSmartPatrol(grid, w, h, bPt, rng),
                    hp = bossHp, maxHp = bossHp, isMiniBoss = true,
                    bossName = "${bDef.name.uppercase()} CAPTAIN",
                    fireRateMult = fireMult * 1.15f, speedMult = speedMult, visionMult = visionMult * 1.05f
                )
            )
            bossTitle = "${bDef.name.uppercase()} CAPTAIN"
            bossSubtitle = "Mini-Boss + Escorts"
            val escorts = (3 + lvl / 35).coerceAtMost(6)
            for (i in 0 until escorts) {
                val ep = takeFree(openFar, 2.2f, placedEnemyPts) ?: break
                placedEnemyPts.add(ep)
                enemies.add(spawnEnemy(unlockedPool[rng.nextInt(unlockedPool.size)], ep, grid, w, h, rng, fireMult, speedMult, visionMult))
            }
        } else {
            val count = GameData.enemyCountForLevel(lvl)
            for (i in 0 until count) {
                val ep = takeFree(openFar, 2.2f, placedEnemyPts) ?: break
                placedEnemyPts.add(ep)
                val eDef = when {
                    lvl <= 2 -> if (i == 0 && lvl == 2) GameData.enemies["raider"]!! else GameData.enemies["bandit"]!!
                    lvl == 3 -> if (i % 2 == 0) GameData.enemies["bandit"]!! else GameData.enemies["raider"]!!
                    else -> unlockedPool[rng.nextInt(unlockedPool.size)]
                }
                enemies.add(spawnEnemy(eDef, ep, grid, w, h, rng, fireMult, speedMult, visionMult))
            }
        }

        // Dogs from L10+
        val unlockedDogs = GameData.dogs.values.filter { it.introLevel <= lvl }
        if (unlockedDogs.isNotEmpty() && (lvl == 10 || lvl % 4 == 2 || lvl >= 35)) {
            val dp = takeFree(openFar, 2f, placedEnemyPts)
            if (dp != null) {
                val dDef = if (lvl == 10) GameData.dogs["scout_dog"]!! else unlockedDogs[rng.nextInt(unlockedDogs.size)]
                val dx = (dp.tx + 0.5f) * TILE_SIZE; val dy = (dp.ty + 0.5f) * TILE_SIZE
                val pat = if (dDef.stationary) listOf(dx to dy) else makeSmartPatrol(grid, w, h, dp, rng)
                dogs.add(DogEntity(dDef, dx, dy, rng.nextFloat() * 360f, dx, dy, pat))
            }
        }

        return GeneratedLevel(
            lvl, world, w, h, type, grid, variant, spawn,
            enemies, dogs, doors, switches, props, bushes, chests, pickups, hazards,
            intelPos = intelPt,
            timeLimitS = (55f + enemies.size * 7f).coerceAtMost(140f),
            bossTitle = bossTitle, bossSubtitle = bossSubtitle
        )
    }

    private fun spawnEnemy(
        def: EnemyDef, pt: Pt, grid: Array<IntArray>, w: Int, h: Int, rng: Random,
        fireMult: Float, speedMult: Float, visionMult: Float
    ): EnemyEntity {
        val ex = (pt.tx + 0.5f) * TILE_SIZE
        val ey = (pt.ty + 0.5f) * TILE_SIZE
        val pat = makeSmartPatrol(grid, w, h, pt, rng)
        val facing = if (pat.size > 1) {
            Math.toDegrees(atan2((pat[1].second - ey).toDouble(), (pat[1].first - ex).toDouble())).toFloat()
        } else {
            (rng.nextInt(4) * 90f)
        }
        return EnemyEntity(
            def = def, x = ex, y = ey, facingDeg = facing, patrol = pat,
            hp = def.hp, maxHp = def.hp,
            fireRateMult = fireMult, speedMult = speedMult, visionMult = visionMult
        )
    }

    private fun makeSmartPatrol(grid: Array<IntArray>, w: Int, h: Int, start: Pt, rng: Random): List<Pair<Float, Float>> {
        val pts = mutableListOf(((start.tx + 0.5f) * TILE_SIZE) to ((start.ty + 0.5f) * TILE_SIZE))
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).shuffled(rng)
        var cur = start
        for ((dx, dy) in dirs) {
            var best = cur
            for (step in 1..4) {
                val nx = cur.tx + dx * step; val ny = cur.ty + dy * step
                if (nx in 1 until w - 1 && ny in 1 until h - 1 && grid[ny][nx] == 0) best = Pt(nx, ny)
                else break
            }
            if (best != cur) {
                pts.add(((best.tx + 0.5f) * TILE_SIZE) to ((best.ty + 0.5f) * TILE_SIZE))
                cur = best
                if (pts.size >= 3) break
            }
        }
        return pts
    }

    private fun bushSpriteForWorld(worldId: Int): String = when (worldId) {
        4 -> "props/bush_flower"
        6 -> "props/bush_orange"
        else -> "props/bush_green"
    }

    private fun bfsDistances(grid: Array<IntArray>, w: Int, h: Int, start: Pt): Array<IntArray> {
        val dist = Array(h) { IntArray(w) { -1 } }
        val q = ArrayDeque<Pt>()
        if (start.ty in 0 until h && start.tx in 0 until w && grid[start.ty][start.tx] == 0) {
            dist[start.ty][start.tx] = 0
            q.add(start)
        }
        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        while (q.isNotEmpty()) {
            val c = q.removeFirst()
            for ((dx, dy) in dirs) {
                val nx = c.tx + dx; val ny = c.ty + dy
                if (nx in 0 until w && ny in 0 until h && grid[ny][nx] == 0 && dist[ny][nx] == -1) {
                    dist[ny][nx] = dist[c.ty][c.tx] + 1
                    q.add(Pt(nx, ny))
                }
            }
        }
        return dist
    }

    fun validate(gl: GeneratedLevel): Boolean {
        val dist = bfsDistances(gl.grid, gl.width, gl.height, gl.playerSpawn)
        if (gl.enemies.isEmpty()) return false
        for (e in gl.enemies) {
            val tx = (e.x / TILE_SIZE).toInt()
            val ty = (e.y / TILE_SIZE).toInt()
            if (tx !in 0 until gl.width || ty !in 0 until gl.height) return false
            if (gl.grid[ty][tx] != 0) return false
            if (dist[ty][tx] < 3) return false
        }
        gl.intelPos?.let { p -> if (dist[p.ty][p.tx] < 0) return false }
        return true
    }
}
