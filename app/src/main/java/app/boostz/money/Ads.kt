package app.boostz.money

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import app.boostz.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * AdMob + consentement Google UMP (RGPD). Rien n'est chargé avant le consentement,
 * et rien du tout pour un utilisateur Premium.
 */
object Ads {
    private const val MIN_INTERVAL_MS = 4 * 60_000L
    private const val FREE_TRANSITIONS = 2

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _privacyOptions = MutableStateFlow(false)
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptions.asStateFlow()

    private val _rewardedReady = MutableStateFlow(false)
    val rewardedReady: StateFlow<Boolean> = _rewardedReady.asStateFlow()

    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var consentRequested = false
    private var lastShown = 0L
    private var transitions = 0

    private val noAds: Boolean get() = Premium.entitled.value

    fun start(activity: Activity) {
        if (noAds || consentRequested) return
        consentRequested = true
        // Une panne des services Google ne doit jamais fermer l'application.
        runCatching { requestConsent(activity) }
    }

    private fun requestConsent(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    updatePrivacyFlag(info)
                    if (info.canRequestAds()) initialize(activity)
                }
            },
            {
                // Hors ligne : on réessaiera à la prochaine ouverture ; consentement déjà connu accepté.
                consentRequested = false
                if (info.canRequestAds()) initialize(activity)
            }
        )
        if (info.canRequestAds()) initialize(activity)
    }

    private fun updatePrivacyFlag(info: ConsentInformation) {
        _privacyOptions.value = info.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }

    private fun initialize(activity: Activity) {
        if (_ready.value) return
        val app = activity.applicationContext
        val started = runCatching { startSdk(app) }.isSuccess
        if (!started) return
        _ready.value = true
        loadInterstitial(activity)
        loadRewarded(activity)
    }

    private fun startSdk(app: Context) {
        MobileAds.initialize(app) {
            // Application audio : les publicités démarrent sans son (possible une fois le SDK prêt).
            runCatching { MobileAds.setAppMuted(true) }
        }
    }

    private fun loadInterstitial(activity: Activity) {
        if (noAds) return
        InterstitialAd.load(
            activity.applicationContext, BuildConfig.ADMOB_INTERSTITIAL, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null }
            }
        )
    }

    private fun loadRewarded(activity: Activity) {
        RewardedAd.load(
            activity.applicationContext, BuildConfig.ADMOB_REWARDED, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewarded = ad
                    _rewardedReady.value = true
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewarded = null
                    _rewardedReady.value = false
                }
            }
        )
    }

    /**
     * À appeler uniquement à une transition naturelle (retour depuis un module du Studio).
     * Jamais pendant un réglage, jamais depuis la protection auditive.
     */
    fun onNaturalTransition(activity: Activity) {
        if (noAds || !_ready.value) return
        transitions++
        val now = SystemClock.elapsedRealtime()
        if (transitions <= FREE_TRANSITIONS || (lastShown != 0L && now - lastShown < MIN_INTERVAL_MS)) return
        val ad = interstitial ?: return loadInterstitial(activity)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = loadInterstitial(activity)
            override fun onAdFailedToShowFullScreenContent(error: AdError) = loadInterstitial(activity)
        }
        interstitial = null
        lastShown = now
        ad.show(activity)
    }

    /** Vidéo facultative, lancée par l'utilisateur. La récompense n'est donnée que si Google la confirme. */
    fun showRewarded(activity: Activity) {
        val ad = rewarded ?: return loadRewarded(activity)
        rewarded = null
        _rewardedReady.value = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = loadRewarded(activity)
        }
        ad.show(activity) { Premium.grantReward() }
    }
}
