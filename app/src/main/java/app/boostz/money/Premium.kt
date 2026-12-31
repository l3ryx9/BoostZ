package app.boostz.money

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import app.boostz.BuildConfig
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class BillingMessage { NONE, UNAVAILABLE, ERROR, PENDING, RESTORED, NOTHING_TO_RESTORE }

/**
 * BoostZ Premium (achat unique à vie) via Google Play Billing.
 *
 * - [owned] : achat confirmé par Google Play (mis en cache pour le hors-ligne).
 * - Un remboursement retire l'achat de la réponse de Play : Premium est alors retiré,
 *   mais uniquement quand la requête a réussi.
 * - [entitled] : achat, ou accès temporaire gagné avec une vidéo récompensée.
 * - Aucun achat n'est jamais simulé. BuildConfig.FREE_ACCESS (réglage par défaut)
 *   ouvre tout, sans achat ni publicité, et masque les écrans Premium.
 */
object Premium : PurchasesUpdatedListener {
    const val PRODUCT_ID = "boostz_premium_lifetime"
    private const val REWARD_MS = 60 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var client: BillingClient? = null
    @Volatile
    private var details: ProductDetails? = null
    private var rewardJob: Job? = null
    private var rewardUntil = 0L

    private val _owned = MutableStateFlow(false)
    val owned: StateFlow<Boolean> = _owned.asStateFlow()

    private val _entitled = MutableStateFlow(BuildConfig.FREE_ACCESS)
    val entitled: StateFlow<Boolean> = _entitled.asStateFlow()

    /** Prix localisé fourni par Google Play (jamais écrit en dur). */
    private val _price = MutableStateFlow<String?>(null)
    val price: StateFlow<String?> = _price.asStateFlow()

    private val _message = MutableStateFlow(BillingMessage.NONE)
    val message: StateFlow<BillingMessage> = _message.asStateFlow()

    private lateinit var appContext: Context

    @Synchronized
    fun init(context: Context) {
        // Accès libre : Google Play Billing n'est même pas démarré.
        if (BuildConfig.FREE_ACCESS || client != null) return
        appContext = context.applicationContext
        _owned.value = prefs().getBoolean("owned", false)
        publish()
        // Sans Google Play (certains Huawei, ROM alternatives) : l'application marche, sans achat.
        client = runCatching {
            BillingClient.newBuilder(appContext)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build()
        }.getOrNull()
        refresh()
    }

    private fun prefs() = appContext.getSharedPreferences("boostz_premium", Context.MODE_PRIVATE)

    private fun publish() {
        _entitled.value = BuildConfig.FREE_ACCESS || _owned.value ||
            SystemClock.elapsedRealtime() < rewardUntil
    }

    /** Vidéo récompensée : une heure d'accès (perdue si le processus s'arrête). */
    fun grantReward() {
        rewardUntil = SystemClock.elapsedRealtime() + REWARD_MS
        publish()
        rewardJob?.cancel()
        rewardJob = scope.launch {
            delay(REWARD_MS + 500)
            publish()
        }
    }

    /** Demandes en attente pendant la connexion à Google Play. */
    private val waiting = ArrayList<(BillingClient?) -> Unit>()
    private var connecting = false

    /** Exécute [block] avec un client connecté, ou null si Google Play est injoignable. */
    private fun withClient(block: (BillingClient?) -> Unit) {
        val c = client ?: return block(null)
        if (c.isReady) return block(c)
        synchronized(waiting) {
            waiting += block
            if (connecting) return
            connecting = true
        }
        runCatching {
            c.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) =
                    flush(c.takeIf { result.responseCode == BillingClient.BillingResponseCode.OK })
                override fun onBillingServiceDisconnected() = flush(null)
            })
        }.onFailure { flush(null) }
    }

    private fun flush(c: BillingClient?) {
        val todo = synchronized(waiting) {
            connecting = false
            waiting.toList().also { waiting.clear() }
        }
        todo.forEach { it(c) }
    }

    /** Vérifie l'état de l'achat et recharge le prix. [userRequested] = bouton « Restaurer ». */
    fun refresh(userRequested: Boolean = false) {
        withClient { c ->
            if (c == null) {
                if (userRequested) _message.value = BillingMessage.UNAVAILABLE
                return@withClient
            }
            queryPrice(c)
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            c.queryPurchasesAsync(params) { result, purchases ->
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    if (userRequested) _message.value = BillingMessage.ERROR
                    return@queryPurchasesAsync
                }
                val mine = purchases.filter { PRODUCT_ID in it.products }
                val bought = mine.firstOrNull { isValid(it) }
                setOwned(bought != null)
                bought?.let { acknowledge(it) }
                if (userRequested) {
                    _message.value = when {
                        bought != null -> BillingMessage.RESTORED
                        mine.any { it.purchaseState == Purchase.PurchaseState.PENDING } -> BillingMessage.PENDING
                        else -> BillingMessage.NOTHING_TO_RESTORE
                    }
                }
            }
        }
    }

    private fun queryPrice(c: BillingClient) {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(PRODUCT_ID)
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val params = QueryProductDetailsParams.newBuilder().setProductList(listOf(product)).build()
        c.queryProductDetailsAsync(params) { result, response ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                details = response.productDetailsList.firstOrNull()
                _price.value = details?.oneTimePurchaseOfferDetails?.formattedPrice
            }
        }
    }

    fun clearMessage() {
        _message.value = BillingMessage.NONE
    }

    fun buy(activity: Activity) {
        _message.value = BillingMessage.NONE
        val d = details
        val c = client
        if (d == null || c == null || !c.isReady) {
            _message.value = BillingMessage.UNAVAILABLE
            refresh()
            return
        }
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()
        val result = c.launchBillingFlow(
            activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).build()
        )
        if (result.responseCode != BillingClient.BillingResponseCode.OK) _message.value = BillingMessage.ERROR
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty()
                .filter { PRODUCT_ID in it.products }
                .forEach {
                    when {
                        isValid(it) -> { setOwned(true); acknowledge(it) }
                        it.purchaseState == Purchase.PurchaseState.PENDING ->
                            _message.value = BillingMessage.PENDING
                        else -> _message.value = BillingMessage.ERROR
                    }
                }
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh(userRequested = true)
            else -> _message.value = BillingMessage.ERROR
        }
    }

    private fun isValid(p: Purchase): Boolean =
        p.purchaseState == Purchase.PurchaseState.PURCHASED &&
            PurchaseVerifier.accepts(BuildConfig.PLAY_LICENSE_KEY, p.originalJson, p.signature)

    /** Sans accusé de réception sous 3 jours, Google rembourse automatiquement l'achat. */
    private fun acknowledge(p: Purchase) {
        if (p.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
        client?.acknowledgePurchase(params) { }
    }

    private fun setOwned(value: Boolean) {
        _owned.value = value
        prefs().edit().putBoolean("owned", value).apply()
        publish()
    }
}
