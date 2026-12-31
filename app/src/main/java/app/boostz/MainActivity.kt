package app.boostz

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.boostz.audio.EqEngine
import app.boostz.audio.NowPlaying
import app.boostz.money.Premium
import app.boostz.ui.BoostRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        EqEngine.init(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (EqEngine.state.value.enabled) {
            EqEngine.ensureService(applicationContext)
        }
        setContent { BoostRoot() }
    }

    override fun onResume() {
        super.onResume()
        NowPlaying.start(this)
        // Revérifie l'achat (restauration, remboursement) à chaque retour dans l'application.
        Premium.refresh()
    }

    override fun onStop() {
        // La sauvegarde des réglages est différée : on la force quand l'appli quitte l'écran.
        EqEngine.flush()
        super.onStop()
    }
}
