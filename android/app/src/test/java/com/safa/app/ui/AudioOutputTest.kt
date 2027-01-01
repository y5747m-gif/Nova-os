package com.safa.app.ui

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioOutputTest {
    @Test fun distinguishesPhoneAndBluetoothOutputsWithoutGuessingA2dpForm() {
        assertEquals("مكبّر صوت الهاتف", AudioOutput(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "").label)
        assertEquals("سماعة أو مكبّر بلوتوث", AudioOutput(2, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "JBL").label)
        assertEquals("سماعة بلوتوث", AudioOutput(3, AudioDeviceInfo.TYPE_BLE_HEADSET, "AirBuds").label)
        assertEquals("مكبّر بلوتوث", AudioOutput(4, AudioDeviceInfo.TYPE_BLE_SPEAKER, "Speaker").label)
        assertEquals("سماعة سلكية", AudioOutput(5, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, "").label)
    }
}
