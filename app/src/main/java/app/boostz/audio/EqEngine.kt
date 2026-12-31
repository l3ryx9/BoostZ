package app.boostz.audio

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import app.boostz.ai.AiTuner
import app.boostz.ai.SoundGoal
import app.boostz.ai.SoundType
import app.boostz.ai.Taste
import app.boostz.hearing.BoostWarning
import app.boostz.edition.Edition
import app.boostz.service.EqService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Moteur audio : par défaut les effets sont attachés à la session audio 0 (mix de sortie global).
 * Dès qu'un lecteur annonce sa session (ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION), les effets
 * sont attachés à ces sessions-là à la place. Android ne garantit ni l'un ni l'autre : selon le
 * fabricant et le lecteur, certaines applications peuvent rester sans effet.
 *
 * Chaîne DynamicsProcessing (Android 9+) :
 *   gain d'entrée (boost « propre »)
 *   → pré-égaliseur 4 bandes (moteur de basses)
 *   → compresseur 3 bandes (contrôle dynamique / normaliseur)
 *   → post-égaliseur 10 bandes
 *   → limiteur par canal (équilibre G/D, et boost en mode d'origine)
 * Tous les calculs sont dans [Dsp].
 */
object EqEngine {
    private lateinit var store: Store
    private lateinit var appContext: Context
    private var ready = false

    private val lock = Any()
    private val persistLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val trigger = MutableSharedFlow<Unit>(
        replay = 1,
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** Sauvegarde différée : pas d'écriture disque à chaque mouvement de curseur. */
    private val persistTrigger = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _deviceProfiles = MutableStateFlow<List<DeviceProfile>>(emptyList())
    val deviceProfiles: StateFlow<List<DeviceProfile>> = _deviceProfiles.asStateFlow()

    /** true si l'appareil déclare un effet Virtualizer (spatialisation). */
    var virtualizerDeclared = false
        private set

    private val _status = MutableStateFlow(EngineStatus())
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    /** Sessions annoncées par les lecteurs, et un jeu d'effets par session ciblée (sous [lock]). */
    private val sessions = LinkedHashSet<Int>()
    private val fxMap = HashMap<Int, GlobalFx>()
    private val repairGate = RepairGate()

    /** Refus de suite de DynamicsProcessing, comptés session par session. */
    private val dpRefusals = HashMap<Int, Int>()
    private var dpBlockedUntil = 0L
    private var savedState: EqState? = null
    private var savedSettings: Settings? = null

    // ------------------------------------------------------------ cycle de vie

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        ready = true
        appContext = context.applicationContext
        store = Store(appContext)
        _state.value = store.loadState()
        _settings.value = store.loadSettings()
        _profiles.value = store.loadProfiles()
        _deviceProfiles.value = store.loadDeviceProfiles()
        virtualizerDeclared = runCatching {
            AudioEffect.queryEffects()?.any { it.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER } == true
        }.getOrDefault(false)
        Edition.init(appContext)
        Devices.start(appContext) { onDeviceChanged(it) }
        savedState = _state.value
        savedSettings = _settings.value
        scope.launch {
            trigger.collectPaced(APPLY_EVERY_MS, onError = { Log.w(TAG, "Application des effets", it) }) { reconcile() }
        }
        scope.launch {
            persistTrigger.collectLatest {
                delay(PERSIST_DELAY_MS)
                persist()
            }
        }
        scope.launch { Edition.entitled.collectLatest { requestApply() } }
        requestApply()
    }

    /** Demande une nouvelle application des effets (anti-rebond de 30 ms). */
    fun requestApply() {
        trigger.tryEmit(Unit)
    }

    private fun requestPersist() {
        persistTrigger.tryEmit(Unit)
    }

    private fun persist() {
        synchronized(persistLock) {
            val s = _state.value
            if (s != savedState) {
                store.saveState(s)
                savedState = s
            }
            val st = _settings.value
            if (st != savedSettings) {
                store.saveSettings(st)
                savedSettings = st
            }
        }
    }

    /** Écrit tout de suite ce qui est en attente (à appeler quand l'application quitte l'écran). */
    fun flush() {
        if (ready) persist()
    }

    fun markIntroSeen() {
        _settings.update { it.copy(introSeen = true) }
        requestPersist()
    }

    /** Allume ou éteint le moteur et gère le service de premier plan. */
    fun setPower(context: Context, on: Boolean) {
        setEnabled(on)
        val app = context.applicationContext
        val intent = Intent(app, EqService::class.java)
        if (on) {
            runCatching { ContextCompat.startForegroundService(app, intent) }
        } else {
            runCatching { app.stopService(intent) }
        }
    }

    fun setEnabled(on: Boolean) {
        repairGate.reset()
        change { it.copy(enabled = on) }
    }

    /** Démarre le service de premier plan seulement s'il ne tourne pas déjà. */
    fun ensureService(context: Context) {
        if (EqService.running) return
        val app = context.applicationContext
        runCatching { ContextCompat.startForegroundService(app, Intent(app, EqService::class.java)) }
    }

    /** Détruit puis recrée les effets (utile si une autre application a pris la main). */
    fun rebuild() {
        synchronized(lock) {
            releaseAll()
            // Oublie aussi les sessions d'un lecteur tué sans avoir annoncé sa fermeture.
            sessions.clear()
            dpRefusals.clear()
            dpBlockedUntil = 0L
        }
        repairGate.reset()
        requestApply()
    }

    /**
     * Recrée les effets qui ne répondent plus ou dont une autre application a pris le contrôle.
     * Appelé toutes les 5 secondes par le service ; [RepairGate] espace et limite les réparations.
     * Seuls les effets défectueux sont recréés : les autres sessions ne sont pas interrompues.
     */
    fun checkHealth() {
        if (!_state.value.enabled) return
        scope.launch {
            try {
                repairGate.check(SystemClock::elapsedRealtime, ::hasBrokenEffect, ::repairBrokenEffects)
            } catch (e: Exception) {
                Log.w(TAG, "Réparation des effets", e)
            }
        }
    }

    private fun hasBrokenEffect(): Boolean = synchronized(lock) { fxMap.values.any { !it.healthy() } }

    private fun repairBrokenEffects() {
        try {
            synchronized(lock) {
                val iter = fxMap.values.iterator()
                while (iter.hasNext()) {
                    val fx = iter.next()
                    if (!fx.healthy()) {
                        fx.release()
                        iter.remove()
                    }
                }
            }
        } finally {
            requestApply()
        }
    }

    // ------------------------------------------------------------ sessions des lecteurs

    /** Un lecteur annonce sa session audio : on y attache les effets. */
    fun openSession(id: Int) {
        if (id <= 0) return
        val added = synchronized(lock) {
            val new = sessions.add(id)
            // Le récepteur est public : on borne le nombre de sessions suivies.
            while (sessions.size > MAX_SESSIONS) forgetSession(sessions.first())
            new
        }
        if (added) {
            repairGate.reset()
            requestApply()
        }
    }

    /** Un lecteur ferme sa session audio : on libère les effets qui y étaient attachés. */
    fun closeSession(id: Int) {
        val removed = synchronized(lock) { forgetSession(id) }
        if (removed) requestApply()
    }

    private fun forgetSession(id: Int): Boolean {
        dpRefusals.remove(id)
        return sessions.remove(id)
    }

    fun playerSession(): Int? = synchronized(lock) { sessions.lastOrNull() }

    private fun releaseAll() {
        fxMap.values.forEach { it.release() }
        fxMap.clear()
    }

    // ------------------------------------------------------------ périphériques

    private fun onDeviceChanged(device: OutputDevice) {
        if (_settings.value.deviceAutoApply && Edition.entitled.value) {
            _deviceProfiles.value.firstOrNull { it.key == device.key }
                ?.let { applyDeviceProfile(it, automatic = true) }
        }
        repairGate.reset()
        // Certains appareils détachent les effets au changement de sortie : on les recrée.
        scope.launch {
            synchronized(lock) { releaseAll() }
            requestApply()
        }
    }

    fun saveDeviceProfile(key: String, label: String) {
        val snapshot = _state.value.copy(enabled = false)
        editDeviceProfiles { list -> list.filter { it.key != key } + DeviceProfile(key, label, snapshot) }
    }

    private fun editDeviceProfiles(block: (List<DeviceProfile>) -> List<DeviceProfile>) = synchronized(profilesLock) {
        val next = block(_deviceProfiles.value)
        _deviceProfiles.value = next
        store.saveDeviceProfiles(next)
    }

    /** Une application automatique (branchement d'un casque) n'augmente jamais le boost de volume. */
    fun applyDeviceProfile(p: DeviceProfile, automatic: Boolean = false) {
        if (!automatic && _settings.value.aiAuto) setAiAuto(false)
        change { deviceState(p, it, automatic) }
    }

    private fun deviceState(p: DeviceProfile, cur: EqState, automatic: Boolean): EqState {
        val wanted = p.state.loudness
        return p.state.copy(
            enabled = cur.enabled,
            loudness = if (automatic) minOf(wanted, cur.loudness) else wanted
        )
    }

    fun deleteDeviceProfile(key: String) {
        editDeviceProfiles { list -> list.filter { it.key != key } }
    }

    // ------------------------------------------------------------ état audio

    private fun change(block: (EqState) -> EqState) {
        _bypass.value = false
        // L'utilisateur touche au son alors qu'une autre application tient les effets : on retente.
        if (_status.value.controlLost) repairGate.reset()
        _state.update(block)
        requestApply()
        requestPersist()
    }

    /** Réglage du son fait à la main : l'utilisateur reprend la main sur l'IA automatique. */
    private fun manual(block: (EqState) -> EqState) {
        if (_settings.value.aiAuto) setAiAuto(false)
        change(block)
    }

    /** Réglage venu de l'IA. Ignoré si la différence n'est pas audible. */
    fun applyAi(block: (EqState) -> EqState) {
        val cur = _state.value
        if (!AiTuner.differs(cur, block(cur))) return
        _state.update { block(it).copy(enabled = it.enabled, loudness = it.loudness, balance = it.balance) }
        requestApply()
        requestPersist()
    }

    private val _bypass = MutableStateFlow(false)

    /** Vrai pendant l'écoute « Avant » (son d'origine). */
    val bypass: StateFlow<Boolean> = _bypass.asStateFlow()
    private var bypassJob: Job? = null

    /** Compare avec le son d'origine ; revient seul au son BoostZ après 10 secondes. */
    fun setBypass(on: Boolean) {
        bypassJob?.cancel()
        _bypass.value = on
        requestApply()
        if (on) bypassJob = scope.launch {
            delay(BYPASS_MS)
            _bypass.value = false
            requestApply()
        }
    }

    /** Sans effet si la bande n'existe pas ou si la valeur n'est pas un nombre. */
    fun setBand(index: Int, db: Float) {
        if (_state.value.withBand(index, db) == null) return
        manual { it.withBand(index, db) ?: it }
    }

    /** Revient au réglage « Personnalisé » (dernière courbe faite à la main). */
    fun applyCustom() = manual { it.copy(bands = it.customBands, presetName = null, smartId = null) }

    fun setEqOn(on: Boolean) = manual { it.copy(eqOn = on) }
    fun setWide(on: Boolean) = change { it.copy(wide = on) }
    fun setClarity(on: Boolean) = manual { it.copy(clarity = on) }

    fun applyPreset(p: Preset) = manual { it.copy(bands = p.gains, presetName = p.name, smartId = null) }

    fun resetBands() = manual {
        it.copy(bands = List(BAND_COUNT) { 0f }, presetName = "Plat", smartId = null)
    }

    fun setBass(v: Int) = manual { it.copy(bass = v.coerceIn(0, 1000)) }
    fun setLoudness(v: Int) = change { it.copy(loudness = v.coerceIn(0, 100)) }

    /** Bouton « Baisser » de l'avertissement : revient sous les paliers d'alerte. */
    fun softenBoost() = change {
        it.copy(
            loudness = minOf(it.loudness, BoostWarning.calmLoudness(it.limiter)),
            bass = minOf(it.bass, BoostWarning.calmBass(it.limiter))
        )
    }

    fun setVirtualizer(v: Int) = manual { it.copy(virtualizer = v.coerceIn(0, 1000), smartId = null) }
    fun setSpatialMode(m: SpatialMode) = manual { it.copy(spatialMode = m, smartId = null) }
    fun setRotation(on: Boolean) = change { it.copy(rotation = on) }
    fun setRotationSec(v: Int) = change {
        it.copy(rotationSec = v.coerceIn(Spatial.MIN_TURN_S, Spatial.MAX_TURN_S))
    }
    fun setBassMode(m: BassMode) = manual { it.copy(bassMode = m, smartId = null) }
    fun setBassCutoff(hz: Float) = change { it.copy(bassCutoff = hz.coerceIn(MIN_BASS_HZ, MAX_BASS_HZ)) }
    fun setBassTone(db: Float) = change { it.copy(bassTone = db.coerceIn(-MAX_TONE_DB, MAX_TONE_DB)) }
    fun setTrebleTone(db: Float) = change { it.copy(trebleTone = db.coerceIn(-MAX_TONE_DB, MAX_TONE_DB)) }
    fun setDynamics(m: DynamicsMode) = manual { it.copy(dynamics = m, smartId = null) }
    fun setNormalizer(on: Boolean) = change { it.copy(normalizer = on) }
    fun setCleanBoost(on: Boolean) = change { it.copy(cleanBoost = on) }
    fun applySmart(p: SmartProfile) = manual { p.applyTo(it) }

    fun setReverb(v: Int) = change { it.copy(reverb = v.coerceIn(0, REVERB_NAMES.lastIndex)) }
    fun setBalance(v: Float) = change { it.copy(balance = v.coerceIn(-1f, 1f)) }
    fun setLimiter(on: Boolean) = change { it.copy(limiter = on) }

    // ------------------------------------------------------------ réglages

    fun setLanguage(code: String) {
        _settings.update { it.copy(lang = code) }
        requestPersist()
    }

    fun setStartOnBoot(on: Boolean) = settingsChange { it.copy(startOnBoot = on) }

    fun setSessionMode(m: SessionMode) {
        settingsChange { it.copy(sessionMode = m) }
        requestApply()
    }

    fun setHearingAlerts(on: Boolean) = settingsChange { it.copy(hearingAlerts = on) }
    fun setHearingThreshold(v: Int) = settingsChange { it.copy(hearingThreshold = v.coerceIn(40, 90)) }
    fun setBreakMinutes(v: Int) = settingsChange { it.copy(breakMinutes = v.coerceIn(0, 240)) }
    fun setAiAuto(on: Boolean) = settingsChange { it.copy(aiAuto = on) }
    fun setAiTaste(type: SoundType, taste: Taste) = settingsChange { it.copy(aiTaste = it.aiTaste + (type to taste)) }
    fun setAiGoal(goal: SoundGoal) = settingsChange { it.copy(aiGoal = goal) }
    fun setDeviceAutoApply(on: Boolean) = settingsChange { it.copy(deviceAutoApply = on) }

    private fun settingsChange(block: (Settings) -> Settings) {
        _settings.update(block)
        requestPersist()
    }

    // ------------------------------------------------------------ profils

    private val profilesLock = Any()

    /** Modifie la liste et la sauvegarde d'un seul tenant. false si [block] refuse (null). */
    private fun editProfiles(block: (List<Profile>) -> List<Profile>?): Boolean = synchronized(profilesLock) {
        val next = block(_profiles.value) ?: return@synchronized false
        _profiles.value = next
        store.saveProfiles(next)
        true
    }

    fun saveProfile(name: String) {
        val snapshot = _state.value.copy(enabled = false, presetName = null)
        editProfiles { ProfileBook.save(it, name, snapshot) }
    }

    fun applyProfile(p: Profile) = manual { cur ->
        p.state.copy(
            enabled = cur.enabled,
            presetName = null
        )
    }

    fun deleteProfile(name: String) {
        editProfiles { ProfileBook.delete(it, name) }
    }

    /** false si le profil n'existe pas, ou si le nom est vide, inchangé ou déjà pris. */
    fun renameProfile(old: String, new: String): Boolean = editProfiles { ProfileBook.rename(it, old, new) }

    fun exportProfile(p: Profile): String =
        JSONObject().put("boostz", 1).put("name", p.name).put("state", p.state.toJson()).toString()

    /** Importe un profil partagé. Toutes les valeurs sont bornées à la lecture. */
    fun importProfile(text: String): Boolean = runCatching {
        require(text.length <= 4000)
        val o = JSONObject(text.substring(text.indexOf('{')))
        require(o.getInt("boostz") == 1)
        val state = eqStateFromJson(o.getJSONObject("state"))
            .copy(enabled = false, presetName = null)
        editProfiles { ProfileBook.import(it, o.getString("name"), state) }
    }.isSuccess

    // ------------------------------------------------------------ application

    private fun reconcile() {
        val settings = _settings.value
        val raw = _state.value
        val before = _bypass.value && raw.enabled
        val s = if (before) Dsp.NEUTRAL else Dsp.entitled(raw, Edition.entitled.value)
        synchronized(lock) {
            if (!s.enabled) {
                releaseAll()
            } else {
                val targets: Set<Int> = when (settings.sessionMode) {
                    SessionMode.GLOBAL -> setOf(GLOBAL_SESSION)
                    SessionMode.PLAYERS -> sessions.toSet()
                    SessionMode.AUTO -> if (sessions.isEmpty()) setOf(GLOBAL_SESSION) else sessions.toSet()
                }
                val iter = fxMap.entries.iterator()
                while (iter.hasNext()) {
                    val e = iter.next()
                    if (e.key !in targets) {
                        e.value.release()
                        iter.remove()
                    }
                }
                val loudDb = Dsp.loudnessDb(s.loudness)
                val output = Devices.current.value
                for (id in targets) {
                    val fx = fxMap.getOrPut(id) { GlobalFx(id) }
                    fx.applyState(s, loudDb, output, phase)
                    if (fx.dpRefused) onDynamicsRefused(id) else dpRefusals.remove(id)
                }
            }
            publishStatus()
        }
    }

    @Volatile
    private var phase = 0f

    /** Fait tourner le son d'un petit pas ([elapsedMs] depuis le précédent). Appelé par le service. */
    fun spin(elapsedMs: Long) {
        val s = Dsp.entitled(_state.value, Edition.entitled.value)
        if (!s.enabled || !s.rotation || _bypass.value) return
        phase = (phase + elapsedMs / 1000f / s.rotationSec) % 1f
        synchronized(lock) { fxMap.values.forEach { it.applyRotation(s, phase) } }
    }

    /**
     * L'appareil a créé DynamicsProcessing mais refuse nos réglages. On recommence ; après trois
     * refus de suite, on passe aux effets classiques pendant dix minutes plutôt que de rester muet.
     */
    private fun onDynamicsRefused(session: Int) {
        fxMap.remove(session)?.release()
        val count = (dpRefusals[session] ?: 0) + 1
        dpRefusals[session] = count
        if (count >= 3) {
            dpRefusals.clear()
            dpBlockedUntil = SystemClock.elapsedRealtime() + DP_BLOCK_MS
        }
        requestApply()
    }

    private fun publishStatus() {
        val f = fxMap.values.firstOrNull()
        _status.value = if (f == null) {
            EngineStatus(playerSessions = sessions.size)
        } else {
            EngineStatus(
                attached = f.dp != null || f.eq != null,
                dynamicsProcessing = f.dp != null,
                virtualizer = f.virt != null,
                reverb = f.rev != null && GLOBAL_SESSION !in fxMap,
                globalMode = GLOBAL_SESSION in fxMap,
                controlLost = fxMap.values.any { it.controlLost },
                playerSessions = sessions.size
            )
        }
    }

    // ------------------------------------------------------------ effets globaux (session 0)

    private class GlobalFx(private val session: Int) {
        var dp: AudioEffect? = null
        var eq: Equalizer? = null       // repli sans DynamicsProcessing
        var bass: BassBoost? = null     // repli sans DynamicsProcessing
        var loud: LoudnessEnhancer? = null  // repli sans DynamicsProcessing
        var rev: PresetReverb? = null
        var virt: Virtualizer? = null
        @Volatile
        var controlLost = false
        var dpRefused = false

        /** Vrai quand le contrôle vient de nous être rendu : l'autre application a pu tout changer. */
        @Volatile
        private var resync = false

        /** Faux si l'effet principal est mort, coupé, ou tenu par une autre application. */
        fun healthy(): Boolean {
            val main = dp ?: eq ?: return false
            return EffectHealth.isHealthy({ main.hasControl() }, { main.enabled })
        }
        private var created = false

        // Dernières valeurs envoyées : on ne rappelle le système que pour ce qui a changé.
        private var lastPre: List<Dsp.PreBand>? = null
        private var lastMbc: List<Dsp.MbcBandParams>? = null
        private var lastInput = Float.NaN
        private val lastPost = arrayOfNulls<FloatArray>(2)
        private val lastLimiter = arrayOfNulls<Dsp.LimiterParams>(2)
        private var lastEqBands: List<Float>? = null
        private var lastBassStrength = -1
        private var lastLoudMb = Int.MIN_VALUE
        private var lastReverb = -1
        private var lastVirt: Pair<Int, Int>? = null

        fun applyRotation(s: EqState, phase: Float) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
            // Pas encore réglé une première fois : applyState s'en charge.
            if (lastPost[0] == null) return
            if (controlLost) return
            dp?.let { d -> runCatching { applyPostEq(d as DynamicsProcessing, s, Dsp.eqCurve(s), phase) } }
        }

        /** Oublie ce qui a été envoyé : tout sera renvoyé à la prochaine application. */
        private fun forgetSent() {
            lastPre = null
            lastMbc = null
            lastInput = Float.NaN
            lastPost.fill(null)
            lastLimiter.fill(null)
            lastEqBands = null
        }

        fun applyState(s: EqState, loudDb: Float, output: OutputDevice, phase: Float) {
            if (!created) {
                created = true
                create()
            }
            if (resync) {
                resync = false
                forgetSent()
                runCatching { (dp ?: eq)?.setEnabled(true) }
            }
            dpRefused = false
            val bands = Dsp.eqCurve(s)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (!controlLost) dp?.let { d ->
                    val failed = runCatching { applyDp(d as DynamicsProcessing, s, bands, loudDb, phase) }.isFailure
                    // Sans le contrôle, Android refuse tout réglage : ce n'est pas une incompatibilité.
                    controlLost = failed && runCatching { !d.hasControl() }.getOrDefault(false)
                    dpRefused = failed && !controlLost
                }
            }
            eq?.let { e ->
                runCatching {
                    val target = Dsp.legacyBands(s)
                    if (lastEqBands != target) {
                        applyEqualizer(e, target)
                        lastEqBands = target
                    }
                }
            }
            bass?.let { b ->
                runCatching {
                    val strength = Dsp.legacyBassStrength(s.bass)
                    if (lastBassStrength != strength) {
                        if (b.strengthSupported) b.setStrength(strength.toShort())
                        b.setEnabled(strength > 0)
                        lastBassStrength = strength
                    }
                }
            }
            loud?.let { l ->
                runCatching {
                    val gainMb = (loudDb * 100f).toInt()
                    if (lastLoudMb != gainMb) {
                        l.setTargetGain(gainMb)
                        l.setEnabled(gainMb > 0)
                        lastLoudMb = gainMb
                    }
                }
            }
            rev?.let { r ->
                runCatching {
                    if (lastReverb != s.reverb) {
                        r.setPreset(s.reverb.toShort())
                        r.setEnabled(s.reverb > 0)
                        lastReverb = s.reverb
                    }
                }
            }
            virt?.let { v ->
                runCatching {
                    val strength = Spatial.virtualizer(s.spatialMode, s.virtualizer)
                    val mode = virtualizerMode(output)
                    val key = strength to mode
                    if (lastVirt != key) {
                        if (v.strengthSupported) v.setStrength(strength.toShort())
                        v.setEnabled(strength > 0)
                        if (strength > 0) {
                            if (!v.forceVirtualizationMode(mode)) {
                                v.forceVirtualizationMode(Virtualizer.VIRTUALIZATION_MODE_AUTO)
                            }
                        }
                        lastVirt = key
                    }
                }
            }
        }

        /** Casque : rendu binaural. Haut-parleurs : transaural. Sortie USB inconnue : au choix d'Android. */
        private fun virtualizerMode(output: OutputDevice): Int = when {
            output.isHeadphones -> Virtualizer.VIRTUALIZATION_MODE_BINAURAL
            output.isSpeaker -> Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL
            else -> Virtualizer.VIRTUALIZATION_MODE_AUTO
        }

        /**
         * Allume l'effet ; s'il refuse, le libère aussitôt au lieu de laisser traîner un effet inutile.
         * Sans le contrôle, le refus est normal : l'effet est gardé, Android nous le rendra peut-être.
         */
        private fun <T : AudioEffect> T.switchedOn(): T {
            val ok = runCatching { setEnabled(true) == AudioEffect.SUCCESS || !hasControl() }.getOrDefault(false)
            if (!ok) {
                runCatching { release() }
                error("effet refusé")
            }
            return this
        }

        private fun create() {
            val blocked = SystemClock.elapsedRealtime() < dpBlockedUntil
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !blocked) {
                dp = runCatching { buildDp() }.getOrNull()
            }
            if (dp == null) {
                // Sans DynamicsProcessing : effets système classiques (même priorité que l'original).
                eq = runCatching { Equalizer(PRIORITY, session).switchedOn() }.getOrNull()
                bass = runCatching { BassBoost(PRIORITY, session) }.getOrNull()
                loud = runCatching { LoudnessEnhancer(session) }.getOrNull()
            }
            rev = runCatching { PresetReverb(PRIORITY, session) }.getOrNull()
            virt = runCatching { Virtualizer(PRIORITY, session) }.getOrNull()
            (dp ?: eq)?.let { main ->
                runCatching {
                    main.setControlStatusListener { _, hasControl ->
                        controlLost = !hasControl
                        if (hasControl) resync = true
                        EqEngine.requestApply()
                    }
                    controlLost = !main.hasControl()
                }
            }
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun buildDp(): AudioEffect {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true, Dsp.PRE_BANDS,    // pré-égaliseur : moteur de basses
                true, Dsp.MBC_BANDS,    // compresseur multibande
                true, BAND_COUNT,       // post-égaliseur : 10 bandes
                true                    // limiteur
            ).build()
            return DynamicsProcessing(PRIORITY, session, config).switchedOn()
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun applyDp(
            d: DynamicsProcessing,
            s: EqState,
            bands: List<Float>,
            loudDb: Float,
            phase: Float
        ) {
            val input = Dsp.inputGainDb(s, loudDb)
            if (lastInput != input) {
                d.setInputGainAllChannelsTo(input)
                lastInput = input
            }

            // Moteur de basses (pré-égaliseur).
            val preTarget = Dsp.preBands(s.bass, s.bassMode, s.bassCutoff)
            if (lastPre != preTarget) {
                val pre = DynamicsProcessing.Eq(true, true, Dsp.PRE_BANDS)
                preTarget.forEachIndexed { i, b ->
                    pre.setBand(i, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb))
                }
                d.setPreEqAllChannelsTo(pre)
                lastPre = preTarget
            }

            // Contrôle dynamique, normaliseur et protection des basses (neutre quand tout est coupé).
            val mbcTarget = Dsp.mbc(s, input)
            if (lastMbc != mbcTarget) {
                val mbc = DynamicsProcessing.Mbc(true, true, Dsp.MBC_BANDS)
                mbcTarget.forEachIndexed { i, b ->
                    mbc.setBand(
                        i,
                        DynamicsProcessing.MbcBand(
                            true, b.cutoffHz, b.attackMs, b.releaseMs, b.ratio,
                            b.thresholdDb, b.kneeDb,
                            -90f, 1f,           // porte de bruit inactive
                            0f, b.postGainDb
                        )
                    )
                }
                d.setMbcAllChannelsTo(mbc)
                lastMbc = mbcTarget
            }

            applyPostEq(d, s, bands, phase)

            // Équilibre et limiteur de chaque canal.
            for (ch in 0..1) {
                val p = Dsp.limiter(s, loudDb, ch == 0)
                if (lastLimiter[ch] != p) {
                    d.setLimiterByChannelIndex(
                        ch,
                        DynamicsProcessing.Limiter(
                            true, true, 0, p.attackMs, p.releaseMs, p.ratio, p.thresholdDb, p.postGainDb
                        )
                    )
                    lastLimiter[ch] = p
                }
            }
        }

        @RequiresApi(Build.VERSION_CODES.P)
        private fun applyPostEq(d: DynamicsProcessing, s: EqState, bands: List<Float>, phase: Float) {
            // Post-égaliseur, canal par canal : première fois en entier, ensuite seules les bandes modifiées.
            for (ch in 0..1) {
                val side = Dsp.channelOffsets(s, ch == 0, phase)
                val target = FloatArray(BAND_COUNT) { i -> bands[i] + side[i] }
                val prev = lastPost[ch]
                if (prev == null) {
                    val post = DynamicsProcessing.Eq(true, true, BAND_COUNT)
                    for (i in 0 until BAND_COUNT) {
                        val band = post.getBand(i)
                        band.setCutoffFrequency(BAND_EDGES[i])
                        band.setGain(target[i])
                        band.setEnabled(true)
                    }
                    d.setPostEqByChannelIndex(ch, post)
                } else {
                    for (i in 0 until BAND_COUNT) {
                        if (prev[i] != target[i]) {
                            d.setPostEqBandByChannelIndex(
                                ch, i, DynamicsProcessing.EqBand(true, BAND_EDGES[i], target[i])
                            )
                        }
                    }
                }
                lastPost[ch] = target
            }
        }

        private fun applyEqualizer(e: Equalizer, bands: List<Float>) {
            val count = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            for (b in 0 until count) {
                val centerHz = e.getCenterFreq(b.toShort()) / 1000f
                val db = Dsp.interpolate(bands, centerHz)
                val level = (db * 100f).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                e.setBandLevel(b.toShort(), level.toShort())
            }
            e.setEnabled(true)
        }

        fun release() {
            listOf<AudioEffect?>(dp, eq, bass, loud, rev, virt).forEach { effect ->
                runCatching { effect?.setEnabled(false) }
                runCatching { effect?.release() }
            }
            dp = null; eq = null; bass = null; loud = null; rev = null; virt = null
        }
    }

    // ------------------------------------------------------------ utilitaires

    private const val PRIORITY = Int.MAX_VALUE
    private const val GLOBAL_SESSION = 0
    private const val PERSIST_DELAY_MS = 500L
    private const val MAX_SESSIONS = 8
    private const val BYPASS_MS = 10_000L
    private const val DP_BLOCK_MS = 10 * 60_000L
    private const val APPLY_EVERY_MS = 30L
    private const val TAG = "BoostZ-Engine"
}
