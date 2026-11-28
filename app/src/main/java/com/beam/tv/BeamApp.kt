package com.beam.tv

import android.app.Application
import com.beam.tv.cast.CastCenter

class BeamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        CastCenter.init(this)
    }
}
