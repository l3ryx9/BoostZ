package app.boostz.edition

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Édition libre : tout est ouvert. Ni achat, ni publicité, ni accès à Internet.
 * L'édition commerciale fournit le même objet dans app/src/commerciale.
 */
object Edition {
    /** Vrai si tous les modules sont accessibles. */
    val entitled: StateFlow<Boolean> = MutableStateFlow(true)

    fun init(context: Context) = Unit
    fun refresh() = Unit
    fun onModuleClosed(activity: Activity) = Unit
    fun diagnostic(): String? = null
}
