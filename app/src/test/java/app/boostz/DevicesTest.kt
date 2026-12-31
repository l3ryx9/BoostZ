package app.boostz

import android.media.AudioDeviceInfo
import app.boostz.audio.DeviceKind
import app.boostz.audio.DeviceTypes
import app.boostz.audio.OutputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicesTest {
    private fun output(vararg types: Int): OutputDevice {
        val (kind, type) = DeviceTypes.active(types.toList())
            ?: (DeviceKind.SPEAKER to AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        return OutputDevice(kind, "Test", type)
    }

    private val speaker = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER

    @Test fun hautParleurBleNEstPasUnCasque() {
        val d = output(speaker, DeviceTypes.BLE_SPEAKER)
        assertEquals(DeviceKind.BLUETOOTH, d.kind)
        assertFalse(d.isHeadphones)
        assertTrue(d.isSpeaker)
    }

    @Test fun usbGeneriqueDetecteMaisPasCommeCasque() {
        val d = output(speaker, AudioDeviceInfo.TYPE_USB_DEVICE)
        assertEquals(DeviceKind.USB, d.kind)
        assertFalse(d.isHeadphones)
        // Un DAC peut alimenter un casque : on n'affirme pas non plus que c'est un haut-parleur.
        assertFalse(d.isSpeaker)
    }

    @Test fun casqueUsbReconnu() {
        assertTrue(output(speaker, AudioDeviceInfo.TYPE_USB_HEADSET).isHeadphones)
        assertEquals(
            "le type précis passe avant le type générique", AudioDeviceInfo.TYPE_USB_HEADSET,
            output(speaker, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET).type
        )
    }

    @Test fun casqueFilaireReconnu() {
        for (type in listOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)) {
            val d = output(speaker, type)
            assertEquals(DeviceKind.WIRED, d.kind)
            assertTrue(d.isHeadphones && !d.isSpeaker)
        }
    }

    @Test fun casquesBluetoothReconnus() {
        for (type in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, DeviceTypes.BLE_HEADSET)) {
            val d = output(speaker, type)
            assertEquals(DeviceKind.BLUETOOTH, d.kind)
            assertTrue(d.isHeadphones)
        }
        assertEquals(DeviceTypes.BLE_HEADSET, output(DeviceTypes.BLE_SPEAKER, DeviceTypes.BLE_HEADSET).type)
    }

    @Test fun rienDeBrancheDonneLeHautParleur() {
        assertNull(DeviceTypes.active(listOf(speaker, 1, 18))) // écouteur d'appel, téléphonie
        assertNull(DeviceTypes.active(emptyList()))
        val d = output(speaker)
        assertTrue(d.isSpeaker && !d.isHeadphones)
    }

    @Test fun cleDesProfilsInchangee() {
        // Les profils déjà enregistrés par casque doivent être retrouvés.
        assertEquals("BLUETOOTH:Test", output(speaker, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).key)
        assertEquals("WIRED:Test", output(speaker, AudioDeviceInfo.TYPE_WIRED_HEADSET).key)
    }
}
