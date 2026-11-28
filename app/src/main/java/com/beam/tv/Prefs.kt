package com.beam.tv

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** Small persisted settings store, exposed as flows so the UI stays in sync. */
object Prefs {
    private lateinit var sp: SharedPreferences

    private val _deviceName = MutableStateFlow(DEFAULT_NAME)
    val deviceName: StateFlow<String> = _deviceName

    private val _autoStart = MutableStateFlow(true)
    val autoStart: StateFlow<Boolean> = _autoStart

    lateinit var uuid: String
        private set

    fun init(context: Context) {
        sp = context.getSharedPreferences("beam", Context.MODE_PRIVATE)
        _deviceName.value = sp.getString(KEY_NAME, null) ?: DEFAULT_NAME
        _autoStart.value = sp.getBoolean(KEY_AUTOSTART, true)
        uuid = sp.getString(KEY_UUID, null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString(KEY_UUID, it).apply()
        }
    }

    fun setDeviceName(name: String) {
        val clean = name.trim().take(32).ifEmpty { DEFAULT_NAME }
        sp.edit().putString(KEY_NAME, clean).apply()
        _deviceName.value = clean
    }

    fun setAutoStart(enabled: Boolean) {
        sp.edit().putBoolean(KEY_AUTOSTART, enabled).apply()
        _autoStart.value = enabled
    }

    const val DEFAULT_NAME = "客厅电视"
    private const val KEY_NAME = "device_name"
    private const val KEY_AUTOSTART = "auto_start"
    private const val KEY_UUID = "uuid"
}
