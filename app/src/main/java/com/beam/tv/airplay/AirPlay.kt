package com.beam.tv.airplay

import android.content.Context
import android.os.Build
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Version-safe facade for the AirPlay receiver. The native core (UxPlay) needs
 * Android 7.0+, so on older systems everything here is a quiet no-op and Beam
 * keeps working as a DLNA-only receiver.
 */
object AirPlay {
    private const val TAG = "BeamAirPlay"

    enum class Status { UNSUPPORTED, STARTING, RUNNING, FAILED }

    internal val _status = MutableStateFlow(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) Status.STARTING else Status.UNSUPPORTED
    )
    val status: StateFlow<Status> = _status

    /** Width / height of the mirrored screen, so the surface keeps the sender's shape. */
    internal val _mirrorAspect = MutableStateFlow(16f / 9f)
    val mirrorAspect: StateFlow<Float> = _mirrorAspect

    /** Short label for status lines, e.g. "已开启". */
    fun label(s: Status): String = when (s) {
        Status.RUNNING -> "已开启"
        Status.STARTING -> "正在启动"
        Status.FAILED -> "启动失败"
        Status.UNSUPPORTED -> "需 Android 7.0+"
    }

    fun start(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        try {
            AirPlayServer.start(context.applicationContext)
        } catch (t: Throwable) {
            // UnsatisfiedLinkError on an unexpected ABI, etc. DLNA keeps working.
            Log.e(TAG, "AirPlay unavailable", t)
            _status.value = Status.FAILED
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        runCatching { AirPlayServer.stop() }
    }

    /** Re-advertise under the new device name. */
    fun restart(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        runCatching { AirPlayServer.restart(context.applicationContext) }
    }

    fun setMirrorSurface(surface: Surface) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        AirPlayServer.setSurface(surface)
    }

    fun clearMirrorSurface(surface: Surface) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        AirPlayServer.clearSurface(surface)
    }
}
