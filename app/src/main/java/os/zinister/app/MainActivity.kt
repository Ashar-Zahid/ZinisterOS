package os.zinister.app

import android.app.Activity
import android.os.Bundle
import os.zinister.app.ui.Palette

class MainActivity : Activity() {
    private lateinit var screen: DiagnosticsScreen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Palette.BG
        window.navigationBarColor = Palette.BG
        screen = DiagnosticsScreen(this)
        setContentView(screen.root)
    }

    override fun onResume() {
        super.onResume()
        screen.onResume()
    }

    override fun onPause() {
        screen.onPause()
        super.onPause()
    }
}
