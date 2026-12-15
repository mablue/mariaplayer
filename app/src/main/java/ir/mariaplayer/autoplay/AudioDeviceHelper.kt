package ir.mariaplayer.autoplay

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat

object AudioDeviceHelper {

    fun hasBluetoothConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_CONNECT,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isExternalOutputType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
        else -> false
    }

    fun isBluetoothAudioType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
        else -> false
    }

    fun getConnectedOutputDevices(context: Context): List<ConnectedAudioDevice> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        val rawDevices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val seenKeys = HashSet<String>()
        val out = ArrayList<ConnectedAudioDevice>()
        for (info in rawDevices) {
            if (!isExternalOutputType(info.type)) continue
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.address.takeIf { it.isNotBlank() && it != "00:00:00:00:00:00" }
            } else null
            val rawName = info.productName?.toString()?.trim().orEmpty()
            val name = rawName.ifBlank { fallbackLabelForType(info.type) }
            val key = addr ?: "${info.type}:${name.lowercase()}"
            if (!seenKeys.add(key)) continue
            out += ConnectedAudioDevice(
                key = key,
                name = name,
                address = addr,
                kind = classifyDeviceKind(name, info.type),
                isConnected = true,
                isBluetooth = isBluetoothAudioType(info.type),
                audioType = info.type,
            )
        }
        return out
    }

    @SuppressLint("MissingPermission")
    fun getKnownAudioDevices(context: Context): List<ConnectedAudioDevice> {
        val connected = getConnectedOutputDevices(context)
        val byAddress = HashMap<String, ConnectedAudioDevice>()
        val connectedNames = HashSet<String>()
        val result = ArrayList<ConnectedAudioDevice>(connected.size + 4)
        for (d in connected) {
            result += d
            d.address?.uppercase()?.let { byAddress[it] = d }
            connectedNames += d.name.trim().lowercase()
        }
        if (hasBluetoothConnectPermission(context)) {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val bonded = try {
                bm?.adapter?.bondedDevices.orEmpty()
            } catch (_: SecurityException) {
                emptySet()
            }
            for (bt in bonded) {
                val addr = try { bt.address } catch (_: SecurityException) { null } ?: continue
                val keyUpper = addr.uppercase()
                if (keyUpper in byAddress) continue
                val name = try {
                    bt.name?.takeIf { it.isNotBlank() }
                } catch (_: SecurityException) {
                    null
                } ?: addr
                if (name.trim().lowercase() in connectedNames) continue
                result += ConnectedAudioDevice(
                    key = addr,
                    name = name,
                    address = addr,
                    kind = classifyDeviceKind(name, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP),
                    isConnected = false,
                    isBluetooth = true,
                    audioType = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                )
            }
        }
        return result.sortedWith(
            compareByDescending<ConnectedAudioDevice> { it.isConnected }
                .thenBy { it.name.lowercase() }
        )
    }

    fun isExternalAudioConnected(context: Context): Boolean =
        getConnectedOutputDevices(context).isNotEmpty()

    private fun fallbackLabelForType(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Audio"
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX / Line Out"
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI Audio"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Audio"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE Headset"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "BLE Speaker"
        else -> "External Audio"
    }
}
