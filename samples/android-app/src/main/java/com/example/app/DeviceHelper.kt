package com.example.app

import android.content.Context
import android.telephony.TelephonyManager

class DeviceHelper(private val context: Context) {

    // Deprecated API: TelephonyManager.getDeviceId() - deprecated since API 26
    fun getDeviceIdentifier(): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        return tm.getDeviceId() ?: "unknown"
    }
}
