package app.boostz

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.boostz.audio.EqEngine

/** Texte dans la langue choisie, hors Compose (service, notifications). */
fun I18n.get(k: K): String = get(k, resolve(EqEngine.settings.value.lang))

/** Texte traduit, recomposé automatiquement quand la langue change. */
@Composable
fun tr(k: K): String {
    val st by EqEngine.settings.collectAsStateWithLifecycle()
    return I18n.get(k, I18n.resolve(st.lang))
}

@Composable
fun trPreset(id: String): String {
    val st by EqEngine.settings.collectAsStateWithLifecycle()
    return I18n.preset(id, I18n.resolve(st.lang))
}
