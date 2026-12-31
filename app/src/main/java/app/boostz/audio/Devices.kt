package app.boostz.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DeviceKind { SPEAKER, WIRED, USB, BLUETOOTH }

@Immutable
data class OutputDevice(val kind: DeviceKind, val name: String, val type: Int) {
    val key: String get() = "${kind.name}:$name"

    /** Vrai seulement si Android annonce un casque ou des écouteurs. */
    val isHeadphones: Boolean get() = DeviceTypes.isHeadphones(type)

    /** Vrai si l'on est sûr que le son sort dans la pièce. Une sortie USB générique n'est ni l'un ni l'autre. */
    val isSpeaker: Boolean get() = kind == DeviceKind.SPEAKER || type == DeviceTypes.BLE_SPEAKER
}

/**
 * Classement des sorties audio d'Android. Calculs purs : les constantes récentes sont recopiées dans
 * l'application à la compilation, un ancien Android n'annonce simplement jamais ces types.
 */
object DeviceTypes {
    const val BLE_HEADSET = 26 // AudioDeviceInfo.TYPE_BLE_HEADSET, API 31
    const val BLE_SPEAKER = 27 // AudioDeviceInfo.TYPE_BLE_SPEAKER, API 31
    private const val HEARING_AID = 23 // AudioDeviceInfo.TYPE_HEARING_AID, API 28

    /** Ordre de priorité habituel du routage Android ; dans un groupe, le type le plus précis d'abord. */
    private val PRIORITY = listOf(
        DeviceKind.BLUETOOTH to listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, BLE_HEADSET, HEARING_AID, BLE_SPEAKER),
        DeviceKind.USB to listOf(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE),
        DeviceKind.WIRED to listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
    )

    /**
     * TYPE_USB_DEVICE est exclu : un DAC ou une carte son peut alimenter un casque comme des enceintes.
     * Le Bluetooth classique est gardé : Android ne dit pas si c'est un casque ou une enceinte.
     */
    fun isHeadphones(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        BLE_HEADSET, HEARING_AID -> true
        else -> false
    }

    /** Sortie la plus probable parmi les types branchés, ou null s'il ne reste que le haut-parleur. */
    fun active(types: List<Int>): Pair<DeviceKind, Int>? {
        for ((kind, wanted) in PRIORITY) {
            wanted.firstOrNull { it in types }?.let { return kind to it }
        }
        return null
    }
}

/** Suit la sortie audio active (haut-parleur, filaire, USB, Bluetooth). */
object Devices {
    private val _current = MutableStateFlow(OutputDevice(DeviceKind.SPEAKER, "", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    val current: StateFlow<OutputDevice> = _current.asStateFlow()

    private var started = false

    fun start(context: Context, onChange: (OutputDevice) -> Unit) {
        if (started) return
        val am = context.applicationContext.getSystemService(AudioManager::class.java) ?: return
        started = true
        fun refresh() {
            val next = detect(am)
            if (next != _current.value) {
                _current.value = next
                onChange(next)
            }
        }
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
        }, Handler(Looper.getMainLooper()))
        _current.value = detect(am)
    }

    private fun detect(am: AudioManager): OutputDevice {
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val (kind, type) = DeviceTypes.active(outputs.map { it.type })
            ?: return OutputDevice(DeviceKind.SPEAKER, "", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        val name = outputs.firstOrNull { it.type == type }?.productName?.toString().orEmpty().take(40)
        return OutputDevice(kind, name, type)
    }
}
