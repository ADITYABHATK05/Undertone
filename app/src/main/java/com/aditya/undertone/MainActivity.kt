package com.aditya.undertone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.aditya.undertone.ui.UndertoneApp
import com.aditya.undertone.ui.theme.UndertoneTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            UndertoneTheme {
                UndertoneApp()
            }
        }
    }
}
