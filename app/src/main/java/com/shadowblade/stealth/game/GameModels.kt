package com.shadowblade.stealth.game

import com.shadowblade.stealth.core.DogDef
import com.shadowblade.stealth.core.EnemyDef
import com.shadowblade.stealth.core.WorldDef

const val TILE_SIZE = 84f

enum class EnemyState { PATROL, SUSPICIOUS, ALERT, SEARCH }
enum class DoorType { GLASS, IRON, SLIDING, GATE, LASER }
enum class PickupType { CASH, GOLD_BAR, COIN, GEM, FIRST_AID, HEALTH_ORB, SPEED_ORB, SHIELD_ORB, DAMAGE_ORB, KEY, INTEL }
enum class HazardType { CAMERA, SPIKE }

data class Pt(val tx: Int, val ty: Int)

class DoorEntity(
    val id: Int,
    val type: DoorType,
    val tx: Int,
    val ty: Int,
    val horizontal: Boolean,
    var open: Boolean = false,
    var broken: Boolean = false,
    var disabledTimer: Float = 0f,
    var hackerLockTimer: Float = 0f,
    var openProgress: Float = 0f,
    var breakHold: Float = 0f,
    val linkedSwitchId: Int = -1
) {
    val cx get() = (tx + 0.5f) * TILE_SIZE
    val cy get() = (ty + 0.5f) * TILE_SIZE
    fun blocksMove(): Boolean = when (type) {
        DoorType.GLASS -> !broken
        DoorType.IRON -> !open
        DoorType.GATE -> !open
        DoorType.SLIDING -> openProgress < 0.65f
        DoorType.LASER -> false
    }
    fun blocksVision(): Boolean = when (type) {
        DoorType.GLASS -> false
        DoorType.IRON -> !open
        DoorType.GATE -> false
        DoorType.SLIDING -> openProgress < 0.5f
        DoorType.LASER -> false
    }
}

class SwitchEntity(
    val id: Int,
    val tx: Int,
    val ty: Int,
    var activated: Boolean = false,
    val isTerminal: Boolean = false
) {
    val cx get() = (tx + 0.5f) * TILE_SIZE
    val cy get() = (ty + 0.5f) * TILE_SIZE
}

class PropEntity(
    val sprite: String,
    var x: Float,
    var y: Float,
    val radius: Float = 26f,
    val blocksVision: Boolean = true,
    val explosive: Boolean = false,
    var destroyed: Boolean = false,
    var hp: Int = 2
)

class BushEntity(val x: Float, val y: Float, val radius: Float = 42f, val sprite: String = "props/bush_green")

class ChestEntity(
    val tier: String,
    val sprite: String,
    val x: Float,
    val y: Float,
    var openProgress: Float = 0f,
    var opened: Boolean = false
)

class PickupEntity(
    val type: PickupType,
    val sprite: String,
    var x: Float,
    var y: Float,
    val value: Int = 0,
    var collected: Boolean = false,
    var bobPhase: Float = 0f
)

class CashNote(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val amount: Int,
    var age: Float = 0f,
    var collected: Boolean = false
)

class HazardEntity(
    val type: HazardType,
    val x: Float,
    val y: Float,
    var angleDeg: Float = 0f,
    val baseAngleDeg: Float = 0f,
    val sweepDeg: Float = 75f,
    var timer: Float = 0f,
    var active: Boolean = false,
    var disabledTimer: Float = 0f,
    var alarmCooldown: Float = 0f
)

class EnemyEntity(
    val def: EnemyDef,
    var x: Float,
    var y: Float,
    var facingDeg: Float,
    val patrol: List<Pair<Float, Float>>,
    var hp: Int,
    val maxHp: Int,
    val isMiniBoss: Boolean = false,
    val isWorldBoss: Boolean = false,
    val bossId: String = "",
    val bossName: String = "",
    val bossSprite: String = "",
    val enraged: Boolean = false,
    val fireRateMult: Float = 1f,
    val speedMult: Float = 1f,
    val visionMult: Float = 1f
) {
    var alive = true
    var state = EnemyState.PATROL
    var stateTimer = 0f
    var patrolIdx = 0
    var lastSeenX = x
    var lastSeenY = y
    var fireCooldown = 0.55f
    var seenPlayerTime = 0f
    var hitFlash = 0f
    var staggerTimer = 0f
    var hackerCooldown = 4f
    var sniperCharge = 0f
    var shieldRegenTimer = 0f
    var energyShield = if (def.shieldRegen) 1 else 0
    var cloakAlpha = if (def.stealthCloak) 0.35f else 1f
    var backStabsDone = 0
    var corpseReported = false
    var deathTimer = 0f
    var deathSpin = 0f

    // Smart pathfinding & smooth animation
    val path = ArrayList<Pt>()
    var pathTimer = 0f
    var stuckTimer = 0f
    var lastCheckX = x
    var lastCheckY = y
    var stridePhase = 0f
    var moveRatio = 0f
    var recoil = 0f

    // World Boss extras
    var bossPhase = 1
    var bossAttackTimer = 1.4f
    var bossSummon66 = false
    var bossSummon33 = false
    var bossStunTimer = 0f
    var bossChargeVx = 0f
    var bossChargeVy = 0f
    var bossCharging = false
    var bossLastDamagedAge = 0f
    var bossToxicTimer = 2f
    var bossWaveIdx = 0
    var scale = if (isWorldBoss) 1.55f else if (isMiniBoss) 1.32f else 1.0f
    var radius = if (isWorldBoss) 38f else if (isMiniBoss) 30f else 24f
    var rayTick = 0
    var cachedConePts = FloatArray(0)
    var cachedConeCount = 0

    fun displaySprite(): String = if (isWorldBoss && bossSprite.isNotEmpty()) bossSprite else def.sprite
}

class DogEntity(
    val def: DogDef,
    var x: Float,
    var y: Float,
    var facingDeg: Float,
    val homeX: Float,
    val homeY: Float,
    val patrol: List<Pair<Float, Float>>
) {
    var alive = true
    var patrolIdx = 0
    var barkCooldown = 0f
    var alertTimer = 0f
    var biteCooldown = 0f
    var stridePhase = 0f
    var deathTimer = 0f
    var radius = 20f
}

class BulletEntity(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val damage: Int,
    var life: Float,
    val isFlame: Boolean = false,
    val isPlayerGrenade: Boolean = false,
    val isPlayerBullet: Boolean = false,
    val color: Int = 0xFFFDE047.toInt()
) {
    var alive = true
}

class MissileTelegraph(
    val x: Float,
    val y: Float,
    val radius: Float,
    var timer: Float,
    val maxTimer: Float,
    val damage: Int
)

class ToxicPool(val x: Float, val y: Float, val radius: Float, var life: Float)

class VfxParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val size: Float,
    val color: Int,
    val sprite: String = ""
)

class FloatingText(
    var x: Float,
    var y: Float,
    var text: String,
    val color: Int,
    var life: Float = 0.8f,
    val scale: Float = 1f
)

class PlayerEntity(
    var x: Float,
    var y: Float,
    var hp: Int,
    var maxHp: Int,
    var shield: Int
) {
    var vx = 0f
    var vy = 0f
    var facingDeg = -90f
    var invulnTimer = 0f
    var speedOrbTimer = 0f
    var damageOrbTimer = 0f
    var shieldOrbTimer = 0f
    var keys = 0
    var inBush = false
    var hiddenBySmoke = false
    var shadowCloakTimer = 0f
    var doubleStabTimer = 0f
    var rollTimer = 0f
    var rollVx = 0f
    var rollVy = 0f

    // Knife lunge-stab + Auto-fire ranged gun!
    var stabTimer = 0f
    var stabRecovery = 0f
    var stabTargetX = 0f
    var stabTargetY = 0f
    var stabSlashAngle = 0f
    var stabSlashLife = 0f
    var gunCooldown = 0f
    var gunRecoil = 0f
    var muzzleFlashTimer = 0f
    var grenadesLeft = 2
    var grenadeCooldown = 0f
    var skillCooldown = 0f
    var allyUsed = false
    var reconRevealTimer = 0f
    var smokeX = 0f
    var smokeY = 0f
    var smokeTimer = 0f
    var radius = 22f
    var stridePhase = 0f
    var moveRatio = 0f
    var dustTimer = 0f
    var damageTaken = 0
    var hitFlash = 0f
}

class GeneratedLevel(
    val levelId: Int,
    val world: WorldDef,
    val width: Int,
    val height: Int,
    val type: String,
    val grid: Array<IntArray>, // 0 floor, 1 wall/crate block
    val tileVariant: Array<IntArray>, // 0..3 visual crate/floor variant
    val playerSpawn: Pt,
    val enemies: MutableList<EnemyEntity>,
    val dogs: MutableList<DogEntity>,
    val doors: MutableList<DoorEntity>,
    val switches: MutableList<SwitchEntity>,
    val props: MutableList<PropEntity>,
    val bushes: MutableList<BushEntity>,
    val chests: MutableList<ChestEntity>,
    val pickups: MutableList<PickupEntity>,
    val hazards: MutableList<HazardEntity>,
    val intelPos: Pt?,
    val timeLimitS: Float,
    val bossTitle: String = "",
    val bossSubtitle: String = ""
)
