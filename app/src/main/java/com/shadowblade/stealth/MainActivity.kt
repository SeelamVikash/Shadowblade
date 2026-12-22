package com.shadowblade.stealth

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.*
import com.shadowblade.stealth.core.*
import com.shadowblade.stealth.game.GameEngine
import com.shadowblade.stealth.game.LevelResult
import com.shadowblade.stealth.ui.GameSurfaceView
import com.shadowblade.stealth.ui.UiFactory
import com.shadowblade.stealth.ui.UiFactory.dp
import kotlin.random.Random

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var engine: GameEngine
    private lateinit var iapService: IAPService
    private var gameView: GameSurfaceView? = null
    private var overlayContainer: FrameLayout? = null
    private var topInset = 0
    private var bottomInset = 0
    private var currentWorldTab = 1
    private var currentShopTab = "regular"
    private var currentScreen = "menu"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        GameData.load(this)
        SaveManager.load(this)
        SpriteBank.init(this)
        SpriteBank.preloadCore()
        AudioEngine.init(this)
        iapService = StubIAPService(this)

        engine = GameEngine(this).apply {
            onLevelEnded = { res -> runOnUiThread { showLevelResultOverlay(res) } }
        }

        root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(UiFactory.BG_DARK))
            setOnApplyWindowInsetsListener { _, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    topInset = sys.top
                    bottomInset = sys.bottom
                } else {
                    @Suppress("DEPRECATION")
                    topInset = insets.systemWindowInsetTop
                    @Suppress("DEPRECATION")
                    bottomInset = insets.systemWindowInsetBottom
                }
                gameView?.topInset = topInset
                gameView?.bottomInset = bottomInset
                insets
            }
        }
        setContentView(root)
        applyFullscreen()
        AudioEngine.setMusicMode("menu")
        showMainMenu()
    }

    private fun applyFullscreen() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    @Suppress("DEPRECATION")
                    window.setDecorFitsSystemWindows(false)
                }
                window.insetsController?.let {
                    it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    )
            }
        } catch (_: Exception) {
        }
    }

    override fun onPause() {
        super.onPause()
        SaveManager.save(this)
        if (currentScreen == "game" && !engine.ended) {
            engine.paused = true
        }
        gameView?.stopLoop()
        AudioEngine.stopMusic()
    }

    override fun onResume() {
        super.onResume()
        applyFullscreen()
        gameView?.startLoop()
        if (currentScreen == "game") {
            AudioEngine.setMusicMode(if (engine.level.type != "normal") "boss" else "game")
        } else {
            AudioEngine.setMusicMode("menu")
        }
    }

    private fun setContent(view: View) {
        gameView?.stopLoop()
        gameView = null
        overlayContainer = null
        root.removeAllViews()
        root.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun makeHeader(titleText: String, showBack: Boolean, onBack: () -> Unit = { showMainMenu() }): LinearLayout {
        val s = SaveManager.state
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(this@MainActivity, 14), topInset + dp(this@MainActivity, 14), dp(this@MainActivity, 14), dp(this@MainActivity, 10))
            if (showBack) {
                addView(UiFactory.button(this@MainActivity, "←", "#1E293B", "#475569", "#FFFFFF", 16f, 8) { onBack() })
                addView(UiFactory.hSpacer(this@MainActivity, 10))
            }
            addView(UiFactory.label(this@MainActivity, titleText, 18f, "#FFFFFF", true).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(pill("$${UiFactory.fmtCash(s.cash)}", "#4ADE80", "#14532D"))
            addView(UiFactory.hSpacer(this@MainActivity, 6))
            addView(pill("◆ ${s.gems}", "#F472B6", "#701A75"))
        }
    }

    private fun pill(text: String, textHex: String, strokeHex: String): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            background = UiFactory.roundedBg("#0F172A", strokeHex, 20f, 2, this@MainActivity)
            setPadding(dp(this@MainActivity, 10), dp(this@MainActivity, 5), dp(this@MainActivity, 10), dp(this@MainActivity, 5))
        }

    // ==================== MAIN MENU (Stylish Live-Map Overlay like Reference!) ====================
    private fun showMainMenu() {
        currentScreen = "menu"
        AudioEngine.setMusicMode("menu")
        SaveManager.checkDailyReset()
        val s = SaveManager.state
        val ch = GameData.characterById(s.selectedCharacter)
        val curLvl = s.highestUnlocked
        val world = GameData.worldForLevel(curLvl)
        val isBoss = GameData.isBossLevel(curLvl)

        // Start live animated patrol arena in the background behind the stylish menu!
        engine.startLevel(curLvl, isDemoBackground = true)
        val bgSurface = GameSurfaceView(this, engine) {}

        val wrapper = FrameLayout(this)
        wrapper.addView(bgSurface, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val uiRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 14), topInset + dp(this@MainActivity, 12), dp(this@MainActivity, 14), bottomInset + dp(this@MainActivity, 16))
        }

        // 1) Top Resource Bar: Gems (+), Cash (+), Settings Gear
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        topBar.addView(UiFactory.glossyButton(this, "◆ ${s.gems}", "#334155", "#1E293B", "#F472B6", "#FFFFFF", 13f, 7) {
            showMissionsAndRewards()
        })
        topBar.addView(UiFactory.hSpacer(this, 8))
        topBar.addView(UiFactory.glossyButton(this, "$ ${UiFactory.fmtCash(s.cash)}  +", "#334155", "#1E293B", "#22C55E", "#FFFFFF", 13f, 7) {
            currentShopTab = "upgrades"; showShop()
        })
        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        topBar.addView(UiFactory.glossyButton(this, "⚙", "#64748B", "#334155", "#1E293B", "#FFFFFF", 18f, 6) {
            showSettings()
        })
        uiRoot.addView(topBar)
        uiRoot.addView(UiFactory.spacer(this, 10))

        // 2) Upper Showcase Row: Left Quick Rail | Center World/Offer Banners | Right Quick Rail
        val upperRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        // Left rail: Daily Gift + Levels Map
        val leftRail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val dailyOn = SaveManager.canClaimDaily()
        leftRail.addView(UiFactory.glossyButton(this, if (dailyOn) "🎁!" else "🎁", if (dailyOn) "#FACC15" else "#475569", if (dailyOn) "#CA8A04" else "#1E293B", "#FEF08A", "#FFFFFF", 16f, 10) {
            showMissionsAndRewards()
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 54), dp(this@MainActivity, 54)) })
        leftRail.addView(UiFactory.spacer(this, 8))
        leftRail.addView(UiFactory.glossyButton(this, "🗺", "#38BDF8", "#0284C7", "#BAE6FD", "#FFFFFF", 16f, 10) {
            currentWorldTab = world.id; showWorldMap()
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 54), dp(this@MainActivity, 54)) })
        upperRow.addView(leftRail)
        upperRow.addView(UiFactory.hSpacer(this, 10))

        // Center stacked glossy World Banner + Featured Ninja Banner
        val banners = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val worldBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiFactory.glossyBg("#1D4ED8", "#1E1B4B", "#FACC15", 14f, 2, this@MainActivity)
            setPadding(dp(this@MainActivity, 10), dp(this@MainActivity, 8), dp(this@MainActivity, 10), dp(this@MainActivity, 8))
            setOnClickListener { AudioEngine.play("click"); currentWorldTab = world.id; showWorldMap() }
        }
        worldBanner.addView(ImageView(this).apply {
            setImageBitmap(SpriteBank.get(world.card))
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 58), dp(this@MainActivity, 44))
        })
        worldBanner.addView(UiFactory.hSpacer(this, 10))
        val wbTxt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        wbTxt.addView(UiFactory.label(this, "WORLD ${world.id}: ${world.name.uppercase()}", 13f, "#FACC15", true).apply { gravity = Gravity.START })
        wbTxt.addView(UiFactory.label(this, "★ ${s.totalStars()}/${GameData.formulas.totalLevels * 3}  •  Tap Map", 11f, "#E2E8F0").apply { gravity = Gravity.START })
        worldBanner.addView(wbTxt)
        banners.addView(worldBanner)
        banners.addView(UiFactory.spacer(this, 8))

        val featBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiFactory.glossyBg("#6D28D9", "#2E1065", "#C084FC", 14f, 2, this@MainActivity)
            setPadding(dp(this@MainActivity, 10), dp(this@MainActivity, 6), dp(this@MainActivity, 10), dp(this@MainActivity, 6))
            setOnClickListener { AudioEngine.play("click"); currentShopTab = "premium"; showShop() }
        }
        featBanner.addView(ImageView(this).apply {
            setImageBitmap(SpriteBank.get("characters/ninja"))
            layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 44), dp(this@MainActivity, 44))
        })
        featBanner.addView(UiFactory.hSpacer(this, 8))
        val fbTxt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        fbTxt.addView(UiFactory.label(this, "SHADOW BLADE ELITE", 12f, "#FDE047", true).apply { gravity = Gravity.START })
        fbTxt.addView(UiFactory.label(this, "Ninja Assassin +50% Speed", 11f, "#F3E8FF").apply { gravity = Gravity.START })
        featBanner.addView(fbTxt)
        banners.addView(featBanner)
        upperRow.addView(banners)
        upperRow.addView(UiFactory.hSpacer(this, 10))

        // Right rail: Shop + Achievements
        val rightRail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        rightRail.addView(UiFactory.glossyButton(this, "🛍", "#EC4899", "#9D174D", "#F9A8D4", "#FFFFFF", 16f, 10) {
            currentShopTab = "regular"; showShop()
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 54), dp(this@MainActivity, 54)) })
        rightRail.addView(UiFactory.spacer(this, 8))
        val achCount = SaveManager.unclaimedAchievementsCount()
        rightRail.addView(UiFactory.glossyButton(this, if (achCount > 0) "🏆$achCount" else "🏆", "#F97316", "#9A3412", "#FDBA74", "#FFFFFF", 14f, 10) {
            showMissionsAndRewards()
        }.apply { layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 54), dp(this@MainActivity, 54)) })
        upperRow.addView(rightRail)
        uiRoot.addView(upperRow)
        uiRoot.addView(UiFactory.spacer(this, 14))

        // 3) Big Glossy Purple "Change Assassin" + Gold "Upgrade" Row (just like Reference Image #2!)
        val heroRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(this@MainActivity, 92))
        }
        val changeCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiFactory.glossyBg("#A855F7", "#6B21A8", "#2E1065", 18f, 3, this@MainActivity)
            setPadding(dp(this@MainActivity, 16), dp(this@MainActivity, 8), dp(this@MainActivity, 14), dp(this@MainActivity, 8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 2.15f)
            setOnClickListener { AudioEngine.play("click"); currentShopTab = "regular"; showShop() }
        }
        val chTxt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        chTxt.addView(UiFactory.label(this, "Change\nAssassin", 17f, "#FFFFFF", true).apply { gravity = Gravity.START })
        chTxt.addView(UiFactory.label(this, "${ch.name} • ${ch.statLabel()}", 11f, "#E9D5FF", true).apply { gravity = Gravity.START })
        changeCard.addView(chTxt)
        changeCard.addView(ImageView(this).apply {
            setImageBitmap(SpriteBank.get(ch.sprite))
            layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 74), dp(this@MainActivity, 74))
        })
        heroRow.addView(changeCard)
        heroRow.addView(UiFactory.hSpacer(this, 10))

        val upgradeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = UiFactory.glossyBg("#FDE047", "#EAB308", "#713F12", 18f, 3, this@MainActivity)
            setPadding(dp(this@MainActivity, 8), dp(this@MainActivity, 8), dp(this@MainActivity, 8), dp(this@MainActivity, 8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener { AudioEngine.play("click"); currentShopTab = "upgrades"; showShop() }
        }
        upgradeCard.addView(UiFactory.label(this, "⚡+", 26f, "#FFFFFF", true))
        upgradeCard.addView(UiFactory.label(this, "Upgrade", 14f, "#FFFFFF", true))
        heroRow.addView(upgradeCard)
        uiRoot.addView(heroRow)
        uiRoot.addView(UiFactory.spacer(this, 12))

        // 4) 3 Stylish Inline Mission / Reward Rows right on the Home Screen!
        val missionsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        // Row A: Free Cash / Daily Reward quick claim
        fun addHomeTaskRow(titleTxt: String, subTxt: String, btnTxt: String, activeGreen: Boolean, onTap: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiFactory.glossyBg("#475569", "#334155", "#1E293B", 14f, 2, this@MainActivity)
                setPadding(dp(this@MainActivity, 14), dp(this@MainActivity, 10), dp(this@MainActivity, 10), dp(this@MainActivity, 10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(this@MainActivity, 8)
                }
            }
            val left = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            left.addView(UiFactory.label(this, titleTxt, 14f, "#FFFFFF", true).apply { gravity = Gravity.START })
            if (subTxt.isNotEmpty()) left.addView(UiFactory.label(this, subTxt, 11f, "#CBD5E1").apply { gravity = Gravity.START })
            row.addView(left)
            row.addView(UiFactory.hSpacer(this, 8))
            row.addView(
                UiFactory.glossyButton(
                    this, btnTxt,
                    if (activeGreen) "#4ADE80" else "#94A3B8",
                    if (activeGreen) "#16A34A" else "#64748B",
                    if (activeGreen) "#14532D" else "#334155",
                    "#FFFFFF", 13f, 8, onTap
                ).apply { minWidth = dp(this@MainActivity, 104) }
            )
            missionsBox.addView(row)
        }

        val homeMissions = if (dailyOn) {
            val nextDay = (s.dailyStreak % 7) + 1
            val dr = GameData.dailyRewards.firstOrNull { it.day == nextDay }
            addHomeTaskRow("Daily Login Bonus (Day $nextDay/7)", dr?.label ?: "$500", "Claim", true) {
                if (SaveManager.claimDaily(this) != null) { AudioEngine.play("chest"); toast("Claimed ${dr?.label}!"); showMainMenu() }
            }
            GameData.dailyMissions.take(2)
        } else {
            // Show all 3 real Daily Missions (no free infinite ad-cash button!)
            GameData.dailyMissions.take(3)
        }

        homeMissions.forEach { m ->
            val prog = (s.missionProgress[m.id] ?: 0).coerceAtMost(m.target)
            val claimed = m.id in s.missionClaimed
            val done = prog >= m.target
            val btnLbl = when {
                claimed -> "Done ✓"
                done -> "Claim\n$${m.rewardCash}"
                else -> "Prize\n$${m.rewardCash}"
            }
            addHomeTaskRow(m.title, "$prog / ${m.target}  •  +${m.rewardGems} Gems", btnLbl, done && !claimed) {
                if (done && !claimed) {
                    s.missionClaimed.add(m.id); s.cash += m.rewardCash; s.gems += m.rewardGems
                    SaveManager.save(this); AudioEngine.play("chest"); showMainMenu()
                } else startGame(curLvl)
            }
        }
        uiRoot.addView(missionsBox)

        // 5) Big Glossy Bottom PLAY / BOSS FIGHT CTA Button!
        val playLabel = if (isBoss) "☠  BOSS FIGHT\nLevel $curLvl" else "▶  PLAY MISSION\nLevel $curLvl"
        val playBtn = UiFactory.glossyButton(
            this, playLabel,
            if (isBoss) "#F87171" else "#4ADE80",
            if (isBoss) "#DC2626" else "#16A34A",
            if (isBoss) "#7F1D1D" else "#14532D",
            "#FFFFFF", 20f, 14
        ) {
            startGame(curLvl)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(this@MainActivity, 18), dp(this@MainActivity, 4), dp(this@MainActivity, 18), dp(this@MainActivity, 4))
            }
        }
        uiRoot.addView(playBtn)

        wrapper.addView(uiRoot, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        gameView?.stopLoop()
        gameView = bgSurface
        overlayContainer = null
        root.removeAllViews()
        root.addView(wrapper, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    // ==================== WORLD MAP (200 LEVELS) ====================
    private fun showWorldMap() {
        currentScreen = "map"
        val s = SaveManager.state
        val rootLin = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiFactory.BG_DARK))
            setPadding(0, 0, 0, bottomInset + dp(this@MainActivity, 10))
        }
        rootLin.addView(makeHeader("WORLD MAP (200)", true))

        // Horizontal world selector tabs
        val tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(this@MainActivity, 12), dp(this@MainActivity, 4), dp(this@MainActivity, 12), dp(this@MainActivity, 8))
        }
        for (w in GameData.worlds) {
            val selected = w.id == currentWorldTab
            tabRow.addView(
                UiFactory.button(
                    this, "W${w.id}: ${w.name.substringBefore(" ")}",
                    if (selected) w.accent else "#1E293B",
                    if (selected) "#FFFFFF" else "#475569",
                    if (selected) "#0F172A" else "#E2E8F0",
                    12f, 8
                ) {
                    currentWorldTab = w.id
                    showWorldMap()
                }
            )
            tabRow.addView(UiFactory.hSpacer(this, 8))
        }
        tabScroll.addView(tabRow)
        rootLin.addView(tabScroll)

        val world = GameData.worlds.first { it.id == currentWorldTab }
        // World Banner Card using extracted world map preview PNG!
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiFactory.roundedBg("#141D35", world.accent, 14f, 2, this@MainActivity)
            setPadding(dp(this@MainActivity, 10), dp(this@MainActivity, 8), dp(this@MainActivity, 12), dp(this@MainActivity, 8))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12), dp(this@MainActivity, 10))
            }
        }
        banner.addView(ImageView(this).apply {
            setImageBitmap(SpriteBank.get(world.card))
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 96), dp(this@MainActivity, 68))
        })
        banner.addView(UiFactory.hSpacer(this, 12))
        val bInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bInfo.addView(UiFactory.label(this, "WORLD ${world.id}: ${world.name.uppercase()}", 16f, world.accent, true).apply { gravity = Gravity.START })
        bInfo.addView(UiFactory.label(this, "Levels ${world.minLevel}–${world.maxLevel} • Final Boss at L${world.maxLevel}", 12f, "#CBD5E1").apply { gravity = Gravity.START })
        banner.addView(bInfo)
        rootLin.addView(banner)

        // Scrollable 4-column node grid
        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12), dp(this@MainActivity, 16))
        }
        val levels = (world.minLevel..world.maxLevel).toList()
        levels.chunked(4).forEach { chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            for (i in 0 until 4) {
                if (i >= chunk.size) {
                    row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                    continue
                }
                val lvl = chunk[i]
                val isBoss = GameData.isBossLevel(lvl)
                val isWBoss = GameData.isWorldBossLevel(lvl)
                val unlocked = lvl <= s.highestUnlocked
                val stars = s.levelStars[lvl] ?: 0
                val bgHex = when {
                    !unlocked -> "#0F172A"
                    isWBoss -> "#7F1D1D"
                    isBoss -> "#450A0A"
                    lvl == s.highestUnlocked -> "#14532D"
                    else -> "#1E293B"
                }
                val strokeHex = when {
                    !unlocked -> "#1E293B"
                    isBoss -> "#EF4444"
                    lvl == s.highestUnlocked -> "#22C55E"
                    stars > 0 -> "#F59E0B"
                    else -> "#475569"
                }
                val node = UiFactory.card(this, bgHex, strokeHex, 8).apply {
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, dp(this@MainActivity, 76), 1f).apply {
                        setMargins(dp(this@MainActivity, 4), dp(this@MainActivity, 4), dp(this@MainActivity, 4), dp(this@MainActivity, 4))
                    }
                    alpha = if (unlocked) 1f else 0.45f
                    if (unlocked) setOnClickListener { AudioEngine.play("click"); startGame(lvl) }
                }
                node.addView(UiFactory.label(this, (if (isBoss) "☠ " else "") + "$lvl", 16f, if (isBoss) "#FCA5A5" else "#FFFFFF", true))
                val sub = when {
                    !unlocked -> "🔒"
                    isWBoss -> "BOSS"
                    else -> "★".repeat(stars) + "☆".repeat(3 - stars)
                }
                node.addView(UiFactory.label(this, sub, 11f, if (stars > 0) "#FACC15" else "#94A3B8"))
                row.addView(node)
            }
            grid.addView(row)
        }
        scroll.addView(grid)
        rootLin.addView(scroll)
        setContent(rootLin)
    }

    // ==================== SHOP, UPGRADES & ALLIES ====================
    private fun showShop() {
        currentScreen = "shop"
        val s = SaveManager.state
        val rootLin = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiFactory.BG_DARK))
            setPadding(0, 0, 0, bottomInset + dp(this@MainActivity, 10))
        }
        rootLin.addView(makeHeader("ARMORY & SHOP", true))

        val tabs = listOf("regular" to "REGULAR", "premium" to "PREMIUM", "legendary" to "LEGEND", "upgrades" to "UPGRADE", "allies" to "ALLIES")
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(this@MainActivity, 8), 0, dp(this@MainActivity, 8), dp(this@MainActivity, 8))
        }
        tabs.forEach { (id, lbl) ->
            val sel = id == currentShopTab
            tabRow.addView(
                UiFactory.button(
                    this, lbl, if (sel) "#F59E0B" else "#1E293B",
                    if (sel) "#FEF08A" else "#475569", if (sel) "#0F172A" else "#E2E8F0", 10f, 8
                ) {
                    currentShopTab = id
                    showShop()
                }.apply {
                    maxLines = 1
                    setPadding(dp(this@MainActivity, 4), dp(this@MainActivity, 9), dp(this@MainActivity, 4), dp(this@MainActivity, 9))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(this@MainActivity, 2), 0, dp(this@MainActivity, 2), 0)
                    }
                }
            )
        }
        rootLin.addView(tabRow)

        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 12), 0, dp(this@MainActivity, 12), dp(this@MainActivity, 16))
        }

        when (currentShopTab) {
            "upgrades" -> {
                GameData.upgrades.values.forEach { up ->
                    val cur = s.upgrades[up.id] ?: 0
                    val maxed = cur >= up.maxLevel
                    val cost = up.costForNext(cur)
                    val card = UiFactory.card(this, "#141D35", if (maxed) "#22C55E" else "#334155", 12).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 8) }
                    }
                    val info = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    info.addView(UiFactory.label(this, "${up.name}  (Lv $cur/${up.maxLevel})", 15f, "#FFFFFF", true).apply { gravity = Gravity.START })
                    info.addView(UiFactory.label(this, "+${up.step} per level", 12f, "#94A3B8").apply { gravity = Gravity.START })
                    card.addView(info)
                    card.addView(UiFactory.button(this, if (maxed) "MAX" else "$${UiFactory.fmtCash(cost)}", if (maxed) "#15803D" else if (s.cash >= cost) "#22C55E" else "#334155", "#475569", "#FFFFFF", 13f, 9) {
                        if (!maxed && s.cash >= cost) {
                            s.cash -= cost
                            s.upgrades[up.id] = cur + 1
                            SaveManager.save(this)
                            AudioEngine.play("chest")
                            showShop()
                        } else if (!maxed) toast("Need more cash!")
                    })
                    list.addView(card)
                }
            }
            "allies" -> {
                list.addView(UiFactory.label(this, "Pick 1 Support Ally (1 use per level)", 12f, "#38BDF8", true))
                list.addView(UiFactory.spacer(this, 8))
                GameData.allies.values.forEach { al ->
                    val owned = al.id in s.unlockedAllies
                    val equipped = s.selectedAlly == al.id
                    val card = UiFactory.card(this, "#141D35", if (equipped) "#22C55E" else "#38BDF8", 12).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 8) }
                    }
                    card.addView(ImageView(this).apply {
                        setImageBitmap(SpriteBank.get(al.sprite))
                        layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 54), dp(this@MainActivity, 54))
                    })
                    card.addView(UiFactory.hSpacer(this, 10))
                    val info = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    info.addView(UiFactory.label(this, al.name, 15f, "#FFFFFF", true).apply { gravity = Gravity.START })
                    info.addView(UiFactory.label(this, al.desc, 12f, "#CBD5E1").apply { gravity = Gravity.START })
                    card.addView(info)
                    val btnText = when {
                        equipped -> "EQUIPPED"
                        owned -> "EQUIP"
                        else -> "$${UiFactory.fmtCash(al.cost)}"
                    }
                    card.addView(UiFactory.button(this, btnText, if (equipped) "#15803D" else if (owned) "#0284C7" else "#22C55E", "#FFFFFF", "#FFFFFF", 12f, 9) {
                        if (owned) {
                            s.selectedAlly = if (equipped) "" else al.id
                            SaveManager.save(this); showShop()
                        } else if (s.cash >= al.cost) {
                            s.cash -= al.cost
                            s.unlockedAllies.add(al.id)
                            s.selectedAlly = al.id
                            SaveManager.save(this); AudioEngine.play("chest"); showShop()
                        } else toast("Need more cash!")
                    })
                    list.addView(card)
                }
            }
            else -> {
                if (currentShopTab == "regular") {
                    val lockedReg = GameData.characters.filter { it.tab == "regular" && it.id !in s.unlockedCharacters }
                    if (lockedReg.isNotEmpty()) {
                        list.addView(UiFactory.button(this, "🎲 UNLOCK RANDOM  ($${UiFactory.fmtCash(GameData.randomUnlockCost)})", "#7C3AED", "#C084FC", "#FFFFFF", 14f, 12) {
                            if (s.cash >= GameData.randomUnlockCost) {
                                s.cash -= GameData.randomUnlockCost
                                val pick = lockedReg[Random.nextInt(lockedReg.size)]
                                s.unlockedCharacters.add(pick.id)
                                s.selectedCharacter = pick.id
                                SaveManager.save(this)
                                AudioEngine.play("chest")
                                toast("Unlocked ${pick.name}!")
                                showShop()
                            } else toast("Need $${UiFactory.fmtCash(GameData.randomUnlockCost)}!")
                        })
                        list.addView(UiFactory.spacer(this, 10))
                    }
                }
                val chars = GameData.characters.filter { it.tab == currentShopTab }.sortedByDescending { it.featured }
                chars.chunked(2).forEach { pair ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    for (i in 0 until 2) {
                        if (i >= pair.size) { row.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }); continue }
                        val ch = pair[i]
                        val owned = ch.id in s.unlockedCharacters
                        val selected = s.selectedCharacter == ch.id
                        val card = UiFactory.card(
                            this, if (ch.featured) "#2E1065" else "#141D35",
                            if (selected) "#22C55E" else if (ch.featured) "#FACC15" else ch.auraColor, 10
                        ).apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(dp(this@MainActivity, 4), dp(this@MainActivity, 4), dp(this@MainActivity, 4), dp(this@MainActivity, 4))
                            }
                        }
                        if (ch.featured) card.addView(UiFactory.label(this, "★ FEATURED ★", 10f, "#FACC15", true))
                        card.addView(ImageView(this).apply {
                            setImageBitmap(SpriteBank.get(ch.sprite))
                            alpha = if (owned) 1f else 0.72f
                            layoutParams = LinearLayout.LayoutParams(dp(this@MainActivity, 82), dp(this@MainActivity, 82))
                        })
                        card.addView(UiFactory.label(this, ch.name, 14f, "#FFFFFF", true))
                        card.addView(UiFactory.label(this, ch.statLabel(), 12f, "#4ADE80", true))
                        if (ch.skillLabel().isNotEmpty()) card.addView(UiFactory.label(this, "Skill: ${ch.skillLabel()}", 11f, "#C084FC", true))
                        card.addView(UiFactory.spacer(this, 6))
                        val btnLbl = when {
                            selected -> "EQUIPPED"
                            owned -> "SELECT"
                            ch.priceGems > 0 && ch.priceCash == 0 -> "◆ ${ch.priceGems}"
                            else -> "$${UiFactory.fmtCash(ch.priceCash)}"
                        }
                        card.addView(UiFactory.button(this, btnLbl, if (selected) "#15803D" else if (owned) "#0284C7" else "#22C55E", "#FFFFFF", "#FFFFFF", 12f, 7) {
                            when {
                                owned -> { s.selectedCharacter = ch.id; SaveManager.save(this); showShop() }
                                ch.priceGems > 0 && ch.priceCash == 0 -> {
                                    if (s.gems >= ch.priceGems) {
                                        s.gems -= ch.priceGems; s.unlockedCharacters.add(ch.id); s.selectedCharacter = ch.id
                                        SaveManager.save(this); AudioEngine.play("chest"); showShop()
                                    } else toast("Need ${ch.priceGems} gems!")
                                }
                                else -> {
                                    if (s.cash >= ch.priceCash) {
                                        s.cash -= ch.priceCash; s.unlockedCharacters.add(ch.id); s.selectedCharacter = ch.id
                                        SaveManager.save(this); AudioEngine.play("chest"); showShop()
                                    } else toast("Need more cash!")
                                }
                            }
                        })
                        row.addView(card)
                    }
                    list.addView(row)
                }
            }
        }
        scroll.addView(list)
        rootLin.addView(scroll)
        setContent(rootLin)
    }

    // ==================== MISSIONS, DAILY & ACHIEVEMENTS ====================
    private fun showMissionsAndRewards() {
        currentScreen = "missions"
        SaveManager.checkDailyReset()
        val s = SaveManager.state
        val rootLin = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiFactory.BG_DARK))
            setPadding(0, 0, 0, bottomInset + dp(this@MainActivity, 10))
        }
        rootLin.addView(makeHeader("REWARDS & MISSIONS", true))

        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 14), 0, dp(this@MainActivity, 14), dp(this@MainActivity, 16))
        }

        // Daily Reward Card
        val canDaily = SaveManager.canClaimDaily()
        val nextDay = (s.dailyStreak % 7) + 1
        val dailyCard = UiFactory.card(this, "#2E1065", if (canDaily) "#FACC15" else "#6B21A8", 14)
        dailyCard.addView(UiFactory.label(this, "🎁 7-DAY DAILY REWARD (Day $nextDay/7)", 15f, "#FACC15", true))
        dailyCard.addView(UiFactory.spacer(this, 6))
        val drDef = GameData.dailyRewards.firstOrNull { it.day == nextDay }
        dailyCard.addView(UiFactory.button(this, if (canDaily) "CLAIM: ${drDef?.label ?: ""}" else "CLAIMED TODAY ✓", if (canDaily) "#22C55E" else "#334155", "#FFFFFF", "#FFFFFF", 14f, 10) {
            if (SaveManager.claimDaily(this) != null) {
                AudioEngine.play("chest")
                toast("Daily reward claimed!")
                showMissionsAndRewards()
            }
        })
        list.addView(dailyCard)
        list.addView(UiFactory.spacer(this, 14))

        // Daily Missions
        list.addView(UiFactory.label(this, "DAILY MISSIONS", 15f, "#38BDF8", true).apply { gravity = Gravity.START })
        list.addView(UiFactory.spacer(this, 6))
        GameData.dailyMissions.forEach { m ->
            val prog = (s.missionProgress[m.id] ?: 0).coerceAtMost(m.target)
            val claimed = m.id in s.missionClaimed
            val done = prog >= m.target
            val card = UiFactory.card(this, "#141D35", if (claimed) "#22C55E" else if (done) "#FACC15" else "#334155", 10).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 6) }
            }
            val inf = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
            inf.addView(UiFactory.label(this, m.title, 14f, "#FFFFFF", true).apply { gravity = Gravity.START })
            inf.addView(UiFactory.label(this, "$prog/${m.target}  •  $${m.rewardCash} + ${m.rewardGems}G", 11f, "#94A3B8").apply { gravity = Gravity.START })
            card.addView(inf)
            card.addView(UiFactory.button(this, if (claimed) "DONE" else if (done) "CLAIM" else "...", if (done && !claimed) "#22C55E" else "#334155", "#475569", "#FFFFFF", 12f, 7) {
                if (done && !claimed) {
                    s.missionClaimed.add(m.id); s.cash += m.rewardCash; s.gems += m.rewardGems
                    SaveManager.save(this); AudioEngine.play("chest"); showMissionsAndRewards()
                }
            })
            list.addView(card)
        }

        list.addView(UiFactory.spacer(this, 14))
        list.addView(UiFactory.label(this, "ACHIEVEMENTS (${s.claimedAchievements.size}/${GameData.achievements.size})", 15f, "#FACC15", true).apply { gravity = Gravity.START })
        list.addView(UiFactory.spacer(this, 6))
        GameData.achievements.forEach { a ->
            val v = SaveManager.achievementValue(a.type).coerceAtMost(a.target)
            val claimed = a.id in s.claimedAchievements
            val done = v >= a.target
            val card = UiFactory.card(this, "#141D35", if (claimed) "#15803D" else if (done) "#FACC15" else "#1E293B", 10).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 6) }
            }
            val inf = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
            inf.addView(UiFactory.label(this, a.title, 13f, "#FFFFFF", true).apply { gravity = Gravity.START })
            inf.addView(UiFactory.label(this, "${a.desc} ($v/${a.target})", 11f, "#94A3B8").apply { gravity = Gravity.START })
            card.addView(inf)
            card.addView(UiFactory.button(this, if (claimed) "✓" else "◆${a.gems}", if (done && !claimed) "#22C55E" else "#334155", "#475569", "#FFFFFF", 12f, 7) {
                if (done && !claimed) {
                    s.claimedAchievements.add(a.id); s.gems += a.gems
                    SaveManager.save(this); AudioEngine.play("chest"); showMissionsAndRewards()
                }
            })
            list.addView(card)
        }

        scroll.addView(list)
        rootLin.addView(scroll)
        setContent(rootLin)
    }

    // ==================== SETTINGS ====================
    private fun showSettings() {
        currentScreen = "settings"
        val s = SaveManager.state
        val rootLin = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(UiFactory.BG_DARK))
            setPadding(0, 0, 0, bottomInset + dp(this@MainActivity, 14))
        }
        rootLin.addView(makeHeader("SETTINGS", true))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(this@MainActivity, 20), dp(this@MainActivity, 10), dp(this@MainActivity, 20), dp(this@MainActivity, 10))
        }
        fun toggleRow(label: String, on: Boolean, onToggle: () -> Unit): LinearLayout =
            UiFactory.card(this, "#141D35", "#334155", 12).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 10) }
                addView(UiFactory.label(this@MainActivity, label, 15f, "#FFFFFF", true).apply { gravity = Gravity.START; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
                addView(UiFactory.button(this@MainActivity, if (on) "ON" else "OFF", if (on) "#22C55E" else "#475569", "#FFFFFF", "#FFFFFF", 13f, 7) { onToggle() })
            }

        body.addView(toggleRow("Sound Effects", s.soundEnabled) { s.soundEnabled = !s.soundEnabled; SaveManager.save(this); showSettings() })
        body.addView(toggleRow("Background Music", s.musicEnabled) { s.musicEnabled = !s.musicEnabled; if (s.musicEnabled) AudioEngine.setMusicMode("menu") else AudioEngine.stopMusic(); SaveManager.save(this); showSettings() })
        body.addView(toggleRow("Haptics / Vibration", s.hapticsEnabled) { s.hapticsEnabled = !s.hapticsEnabled; SaveManager.save(this); showSettings() })

        val qNames = listOf("LOW", "MEDIUM", "HIGH")
        body.addView(UiFactory.card(this, "#141D35", "#334155", 12).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(this@MainActivity, 10) }
            addView(UiFactory.label(this@MainActivity, "Graphics Quality", 15f, "#FFFFFF", true).apply { gravity = Gravity.START; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
            addView(UiFactory.button(this@MainActivity, qNames[s.graphicsQuality], "#0284C7", "#7DD3FC", "#FFFFFF", 13f, 7) {
                s.graphicsQuality = (s.graphicsQuality + 1) % 3; SaveManager.save(this@MainActivity); showSettings()
            })
        })

        body.addView(UiFactory.button(this, "PRIVACY POLICY", "#1E293B", "#475569", "#E2E8F0", 14f, 12) {
            AlertDialog.Builder(this).setTitle("Privacy Policy").setMessage(GameData.strings["privacy"] ?: "Offline-first game. No personal data is collected.").setPositiveButton("OK", null).show()
        })
        body.addView(UiFactory.spacer(this, 8))
        body.addView(UiFactory.button(this, "RESTORE PURCHASES", "#1E293B", "#475569", "#E2E8F0", 14f, 12) {
            iapService.restorePurchases { msg -> toast(msg) }
        })
        body.addView(UiFactory.spacer(this, 16))
        body.addView(UiFactory.button(this, "RESET ALL PROGRESS", "#7F1D1D", "#EF4444", "#FCA5A5", 13f, 10) {
            AlertDialog.Builder(this).setTitle("Reset Progress?").setMessage("Erase all cash, gems, unlocks, and stars?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset") { _, _ -> SaveManager.resetAll(this); showMainMenu() }
                .show()
        })

        rootLin.addView(body)
        setContent(rootLin)
    }

    // ==================== GAMEPLAY ====================
    private fun startGame(levelId: Int) {
        currentScreen = "game"
        engine.startLevel(levelId)

        val frame = FrameLayout(this)
        val sv = GameSurfaceView(this, engine) {
            runOnUiThread { showPauseOverlay() }
        }.apply {
            this.topInset = this@MainActivity.topInset
            this.bottomInset = this@MainActivity.bottomInset
        }
        val ov = FrameLayout(this)
        frame.addView(sv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(ov, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        root.removeAllViews()
        root.addView(frame, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        gameView = sv
        overlayContainer = ov
    }

    private fun showPauseOverlay() {
        val ov = overlayContainer ?: return
        if (engine.ended) return
        engine.paused = true
        ov.removeAllViews()

        val dim = FrameLayout(this).apply { setBackgroundColor(Color.argb(185, 5, 10, 20)) }
        val card = UiFactory.card(this, "#141D35", "#38BDF8", 22).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(dp(this@MainActivity, 290), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }
        card.addView(UiFactory.title(this, "PAUSED", 26f, "#FACC15"))
        card.addView(UiFactory.spacer(this, 16))
        card.addView(UiFactory.button(this, "▶ RESUME", "#22C55E", "#15803D", "#FFFFFF", 16f, 12) {
            ov.removeAllViews(); engine.paused = false
        }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
        card.addView(UiFactory.spacer(this, 10))
        card.addView(UiFactory.button(this, "↻ RESTART", "#1E293B", "#F59E0B", "#FACC15", 15f, 11) {
            startGame(engine.level.levelId)
        }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
        card.addView(UiFactory.spacer(this, 10))
        card.addView(UiFactory.button(this, "⌂ HOME", "#1E293B", "#64748B", "#E2E8F0", 15f, 11) {
            showMainMenu()
        }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
        dim.addView(card)
        ov.addView(dim)
    }

    private fun showLevelResultOverlay(res: LevelResult) {
        val ov = overlayContainer ?: return
        ov.removeAllViews()
        var doubled = false

        val dim = FrameLayout(this).apply { setBackgroundColor(Color.argb(195, 5, 10, 20)) }
        val card = UiFactory.card(this, "#141D35", if (res.victory) "#22C55E" else "#EF4444", 22).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = FrameLayout.LayoutParams(dp(this@MainActivity, 320), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }

        if (res.victory) {
            card.addView(UiFactory.title(this, if (res.levelId == 200) "VICTORY! GAME CLEAR" else "SECTOR CLEARED!", 23f, "#4ADE80"))
            card.addView(UiFactory.label(this, "★".repeat(res.stars) + "☆".repeat(3 - res.stars), 34f, "#FACC15", true))
            val cashTv = UiFactory.label(this, "+$${UiFactory.fmtCash(res.cashEarned)}", 22f, "#4ADE80", true)
            card.addView(cashTv)
            if (res.gemsEarned > 0) card.addView(UiFactory.label(this, "+${res.gemsEarned} GEMS", 16f, "#F472B6", true))
            if (res.chestRewardText.isNotEmpty()) card.addView(UiFactory.label(this, "🎁 ${res.chestRewardText}", 13f, "#FACC15", true))
            card.addView(UiFactory.label(this, "Time: ${res.timeS.toInt()}s  •  Kills: ${res.kills}/${res.totalEnemies}" + (if (res.gotIntel) "  •  Intel ✓" else ""), 12f, "#CBD5E1"))
            card.addView(UiFactory.spacer(this, 14))

            val dblBtn = UiFactory.button(this, "🎬 2x CASH (AD)", "#7C3AED", "#C084FC", "#FFFFFF", 14f, 10) {
                if (!doubled) {
                    StubAdService.showRewarded("double_cash", {
                        doubled = true
                        SaveManager.state.cash += res.cashEarned
                        SaveManager.save(this)
                        cashTv.text = "+$${UiFactory.fmtCash(res.cashEarned * 2)} (2x!)"
                        toast("Bonus $${res.cashEarned} added!")
                    })
                }
            }
            card.addView(dblBtn.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
            card.addView(UiFactory.spacer(this, 10))

            val nextLvl = (res.levelId + 1).coerceAtMost(GameData.formulas.totalLevels)
            card.addView(UiFactory.button(this, if (res.levelId >= 200) "PLAY AGAIN" else "NEXT LEVEL ($nextLvl) →", "#22C55E", "#15803D", "#FFFFFF", 16f, 12) {
                StubAdService.maybeShowInterstitial(res.levelId, res.isBoss) {
                    startGame(if (res.levelId >= 200) 1 else nextLvl)
                }
            }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
            card.addView(UiFactory.spacer(this, 8))
            val subRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) }
            subRow.addView(UiFactory.button(this, "REPLAY", "#1E293B", "#475569", "#E2E8F0", 13f, 9) { startGame(res.levelId) }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
            subRow.addView(UiFactory.hSpacer(this, 8))
            subRow.addView(UiFactory.button(this, "HOME", "#1E293B", "#475569", "#E2E8F0", 13f, 9) { showMainMenu() }.apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
            card.addView(subRow)
        } else {
            card.addView(UiFactory.title(this, "MISSION FAILED", 25f, "#EF4444"))
            card.addView(UiFactory.label(this, "Kills: ${res.kills}/${res.totalEnemies}  •  Saved +$${res.cashEarned}", 13f, "#CBD5E1"))
            card.addView(UiFactory.spacer(this, 14))
            if (!engine.reviveUsed) {
                card.addView(UiFactory.button(this, "🎬 REVIVE (AD)", "#22C55E", "#15803D", "#FFFFFF", 15f, 11) {
                    StubAdService.showRewarded("revive", { ov.removeAllViews(); engine.revivePlayer() })
                }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
                card.addView(UiFactory.spacer(this, 8))
                card.addView(UiFactory.button(this, "◆ REVIVE (${GameData.reviveGems} GEMS)", "#7C3AED", "#C084FC", "#FFFFFF", 14f, 10) {
                    if (SaveManager.state.gems >= GameData.reviveGems) {
                        SaveManager.state.gems -= GameData.reviveGems
                        SaveManager.save(this)
                        ov.removeAllViews(); engine.revivePlayer()
                    } else toast("Need ${GameData.reviveGems} gems!")
                }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
                card.addView(UiFactory.spacer(this, 10))
            }
            card.addView(UiFactory.button(this, "↻ RETRY", "#F59E0B", "#FEF08A", "#0F172A", 16f, 12) {
                startGame(res.levelId)
            }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
            card.addView(UiFactory.spacer(this, 8))
            card.addView(UiFactory.button(this, "⌂ HOME", "#1E293B", "#475569", "#E2E8F0", 14f, 10) {
                showMainMenu()
            }.apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT) })
        }

        dim.addView(card)
        ov.addView(dim)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when (currentScreen) {
            "game" -> {
                if (engine.ended) showMainMenu()
                else if (engine.paused) {
                    overlayContainer?.removeAllViews()
                    engine.paused = false
                } else showPauseOverlay()
            }
            "map", "shop", "missions", "settings" -> showMainMenu()
            else -> {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
