package com.beam.tv.ui.player

import android.os.Bundle
import android.view.KeyEvent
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
                    registerKeys = { keyHandler = it },
                )
            }
        }
    }

    private var keyHandler: ((KeyEvent) -> Boolean)? = null
    private val consumedDown = HashSet<Int>()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (keyHandler?.invoke(event) == true) {
                consumedDown += event.keyCode
                return true
            }
            KeyEvent.ACTION_UP -> if (consumedDown.remove(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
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
