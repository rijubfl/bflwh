package com.bfl.bflwh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bfl.bflwh.navigation.AppNavHost
import com.bfl.bflwh.ui.theme.BflWhTheme
import com.bfl.bflwh.ui.update.AppUpdateGate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BflWhTheme {
                AppNavHost()
                AppUpdateGate()
            }
        }
    }
}
