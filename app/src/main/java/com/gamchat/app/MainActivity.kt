package com.gamchat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gamchat.app.ui.GamChatRoot
import com.gamchat.app.ui.theme.GamChatTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as GamChatApplication).container
        setContent {
            GamChatTheme {
                GamChatRoot(container)
            }
        }
    }
}
