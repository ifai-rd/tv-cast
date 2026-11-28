package com.beam.tv.ui.player

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.beam.tv.cast.CastCenter
import com.beam.tv.ui.theme.BeamTheme

class PlayerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            BeamTheme {
                PlayerScreen(
                    onExit = {
                        CastCenter.stopByUser()
                        finish()
                    },
                    onFinished = { finish() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        super.onStop()
        visible = false
        // Leaving with the Home button pauses rather than playing on unseen.
        if (!isFinishing && CastCenter.media.value != null) CastCenter.pause()
    }

    companion object {
        @Volatile
        var visible = false
    }
}
