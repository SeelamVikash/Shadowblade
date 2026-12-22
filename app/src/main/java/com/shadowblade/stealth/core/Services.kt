package com.shadowblade.stealth.core

import android.content.Context

interface AdService {
    fun showRewarded(placement: String, onReward: () -> Unit, onClosed: () -> Unit = {})
    fun maybeShowInterstitial(levelCompleted: Int, isBoss: Boolean, onDone: () -> Unit)
}

interface IAPService {
    fun purchase(productId: String, onSuccess: () -> Unit, onError: (String) -> Unit)
    fun restorePurchases(onDone: (String) -> Unit)
}

/**
 * Offline-first stub implementations for development and zero-network play.
 * Swap in AdMob / Google Play Billing implementations at release time.
 */
object StubAdService : AdService {
    override fun showRewarded(placement: String, onReward: () -> Unit, onClosed: () -> Unit) {
        // Offline stub grants the reward immediately with a short simulated action.
        onReward()
        onClosed()
    }

    override fun maybeShowInterstitial(levelCompleted: Int, isBoss: Boolean, onDone: () -> Unit) {
        val s = SaveManager.state
        if (s.adsRemoved || isBoss || levelCompleted <= 10) {
            onDone()
            return
        }
        s.levelsSinceInterstitial++
        if (s.levelsSinceInterstitial >= 3) {
            s.levelsSinceInterstitial = 0
            // Production AdMob hook goes here (use test ad unit IDs until release)
        }
        onDone()
    }
}

class StubIAPService(private val context: Context) : IAPService {
    override fun purchase(productId: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
        if (productId == "remove_ads") {
            SaveManager.state.adsRemoved = true
            SaveManager.save(context)
            onSuccess()
        } else {
            onError("Offline stub: connect Play Billing for $productId")
        }
    }

    override fun restorePurchases(onDone: (String) -> Unit) {
        onDone(if (SaveManager.state.adsRemoved) "Remove Ads active." else "No purchases to restore (offline mode).")
    }
}
