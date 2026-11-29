package com.jmdargere.scansmart

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.jmdargere.scansmart.ui.ScanSmartApp
import com.jmdargere.scansmart.ui.ScanSmartTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { ScanSmartTheme { ScanSmartApp(vm) } }
    }

    override fun onResume() {
        super.onResume()
        // nouvelle version ? (bandeau orange sur l'accueil)
        vm.verifierMiseAJour(false)
        vm.rafraichirDocuments()
    }
}
