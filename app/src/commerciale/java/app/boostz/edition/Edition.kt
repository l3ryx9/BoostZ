package app.boostz.edition

import android.app.Activity
import android.content.Context
import app.boostz.money.Ads
import app.boostz.money.Premium
import kotlinx.coroutines.flow.StateFlow

/** Édition commerciale : achat unique Premium et publicités pour les autres. */
object Edition {
    val entitled: StateFlow<Boolean> get() = Premium.entitled

    fun init(context: Context) = Premium.init(context)

    /** Revérifie l'achat (restauration, remboursement). */
    fun refresh() = Premium.refresh()
    fun onModuleClosed(activity: Activity) = Ads.onNaturalTransition(activity)
    fun diagnostic(): String? = "Google Play price=${Premium.price.value ?: "unavailable"}"
}
