package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.telefam.forrum.data.push.TelefamNotificationManager
import com.telefam.forrum.ui.TelefamApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TelefamNotificationManager.ensureChannels(applicationContext)
        handleNotificationDeepLink(intent)
        enableEdgeToEdge()
        setContent {
            TelefamApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationDeepLink(intent)
    }

    private fun handleNotificationDeepLink(intent: Intent?) {
        val convId = intent?.getStringExtra(TelefamNotificationManager.EXTRA_DEEP_LINK_CONVERSATION_ID)?.trim()
        val ownerId = intent?.getStringExtra(TelefamNotificationManager.EXTRA_DEEP_LINK_OWNER_USER_ID)?.trim()
        if (!convId.isNullOrBlank() && !ownerId.isNullOrBlank()) {
            TelefamNotificationManager.publishDeepLink(ownerId, convId)
        }
    }
}
