package app.boostz.compat

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.boostz.BuildConfig
import app.boostz.ai.AiSound
import app.boostz.audio.Analyzer
import app.boostz.audio.Devices
import app.boostz.audio.EqEngine
import app.boostz.money.Premium

/** Ce que ce téléphone sait faire, et un diagnostic à partager en cas de problème. */
object Compat {
    /** Effets que le fabricant déclare (déclaré ne veut pas toujours dire fonctionnel). */
    fun declaredEffects(): List<String> = runCatching {
        AudioEffect.queryEffects().orEmpty().map { it.name.orEmpty() }.filter { it.isNotBlank() }.distinct().sorted()
    }.getOrDefault(emptyList())

    /** true si Android peut couper BoostZ en arrière-plan pour économiser la batterie. */
    fun batteryRestricted(context: Context): Boolean = runCatching {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == false
    }.getOrDefault(false)

    /** Ouvre la liste système ; à défaut, la fiche de l'application (certains fabricants l'ont retirée). */
    fun openBatterySettings(context: Context) {
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
        for (intent in listOf(list, details)) {
            val ok = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
    }

    /** Texte technique en anglais, sans aucune donnée personnelle. */
    fun report(context: Context): String {
        val st = EqEngine.status.value
        val s = EqEngine.state.value
        val cfg = context.resources.configuration
        return buildString {
            appendLine("BoostZ ${BuildConfig.VERSION_NAME}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Screen: ${cfg.screenWidthDp}x${cfg.screenHeightDp} dp, font x${cfg.fontScale}")
            appendLine("Engine: on=${s.enabled} attached=${st.attached} global=${st.globalMode} mode=${EqEngine.settings.value.sessionMode}")
            appendLine("DynamicsProcessing=${st.dynamicsProcessing} Virtualizer=${st.virtualizer} Reverb=${st.reverb}")
            appendLine("Control lost=${st.controlLost} Player sessions=${st.playerSessions}")
            appendLine("Output: ${Devices.current.value.kind}")
            appendLine("Analysis: permission=${Analyzer.hasPermission(context)} available=${Analyzer.available.value}")
            appendLine("AI: phase=${AiSound.state.value.phase} time=${AiSound.lastMs} ms")
            appendLine("Battery restricted=${batteryRestricted(context)}")
            appendLine("Volume=${s.loudness} Bass=${s.bass} 3D=${s.spatialMode}/${s.virtualizer} rotation=${s.rotation}")
            if (!BuildConfig.FREE_ACCESS) appendLine("Google Play price=${Premium.price.value ?: "unavailable"}")
            append("Effects: ${declaredEffects().joinToString()}")
        }
    }
}
