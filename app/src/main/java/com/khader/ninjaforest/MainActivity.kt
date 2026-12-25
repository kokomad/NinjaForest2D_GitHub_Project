package com.khader.ninjaforest

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.view.View

class MainActivity : Activity() {
    private lateinit var game: NinjaGameView

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        game = NinjaGameView(this)
        setContentView(game)
    }

    override fun onPause() { super.onPause(); game.pauseGame() }
    override fun onResume() { super.onResume(); game.resumeGame() }
    override fun onDestroy() { game.stopGame(); super.onDestroy() }
}
