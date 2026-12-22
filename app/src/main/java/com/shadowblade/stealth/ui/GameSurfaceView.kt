package com.shadowblade.stealth.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.shadowblade.stealth.game.GameEngine
import com.shadowblade.stealth.game.GameRenderer
import kotlin.math.hypot

class GameSurfaceView(
    context: Context,
    val engine: GameEngine,
    private val onPauseTap: () -> Unit
) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private val renderer = GameRenderer()
    @Volatile private var running = false
    private var thread: Thread? = null
    private var joyPointerId = -1

    var topInset = 0
    var bottomInset = 0

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        startLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopLoop()
    }

    fun startLoop() {
        if (running) return
        running = true
        thread = Thread(this, "ShadowBladeLoop").apply { start() }
    }

    fun stopLoop() {
        running = false
        try { thread?.join(400) } catch (_: Exception) {}
        thread = null
    }

    override fun run() {
        var lastNs = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = ((now - lastNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
            lastNs = now

            try {
                engine.update(dt)
            } catch (_: Exception) {
            }

            val h = holder
            if (h.surface.isValid) {
                val canvas = try { h.lockHardwareCanvas() } catch (_: Exception) {
                    try { h.lockCanvas() } catch (_: Exception) { null }
                }
                if (canvas != null) {
                    try {
                        renderer.draw(canvas, engine, width, height, topInset, bottomInset)
                    } finally {
                        try { h.unlockCanvasAndPost(canvas) } catch (_: Exception) {}
                    }
                }
            }

            val frameMs = (System.nanoTime() - now) / 1_000_000L
            val sleepMs = (16L - frameMs).coerceAtLeast(1L)
            try { Thread.sleep(sleepMs) } catch (_: InterruptedException) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (engine.demoMode) return false
        val action = event.actionMasked
        val idx = event.actionIndex
        val id = event.getPointerId(idx)
        val x = event.getX(idx)
        val y = event.getY(idx)

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (renderer.pauseBtn.contains(x, y)) {
                    onPauseTap()
                    return true
                }
                if (renderer.grenadeBtn.contains(x, y)) {
                    engine.triggerGrenade()
                    return true
                }
                if (!renderer.skillBtn.isEmpty && renderer.skillBtn.contains(x, y)) {
                    engine.triggerSkill()
                    return true
                }
                if (!renderer.allyBtn.isEmpty && renderer.allyBtn.contains(x, y)) {
                    engine.triggerAlly()
                    return true
                }
                // Floating virtual joystick on lower 75% of screen
                if (joyPointerId == -1 && y >= height * 0.22f) {
                    joyPointerId = id
                    engine.joyActive = true
                    engine.joyOriginX = x
                    engine.joyOriginY = y
                    engine.joyCurX = x
                    engine.joyCurY = y
                    engine.moveDirX = 0f
                    engine.moveDirY = 0f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (joyPointerId != -1) {
                    val pIdx = event.findPointerIndex(joyPointerId)
                    if (pIdx >= 0) {
                        val mx = event.getX(pIdx)
                        val my = event.getY(pIdx)
                        val dx = mx - engine.joyOriginX
                        val dy = my - engine.joyOriginY
                        val dist = hypot(dx, dy)
                        val maxR = 108f
                        if (dist > 8f) {
                            val clamped = dist.coerceAtMost(maxR)
                            engine.joyCurX = engine.joyOriginX + dx / dist * clamped
                            engine.joyCurY = engine.joyOriginY + dy / dist * clamped
                            val mag = (clamped / maxR).coerceIn(0f, 1f)
                            engine.moveDirX = (dx / dist) * mag
                            engine.moveDirY = (dy / dist) * mag
                        } else {
                            engine.joyCurX = mx
                            engine.joyCurY = my
                            engine.moveDirX = 0f
                            engine.moveDirY = 0f
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (id == joyPointerId || action == MotionEvent.ACTION_CANCEL) {
                    joyPointerId = -1
                    engine.joyActive = false
                    engine.moveDirX = 0f
                    engine.moveDirY = 0f
                }
            }
        }
        return true
    }
}
