package com.example.crash

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.MainActivity
import kotlin.system.exitProcess

class CrashRecoveryActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val reason = intent.getStringExtra(CrashHandler.EXTRA_REASON) ?: "Unexpected error"
        val loopGuard = intent.getBooleanExtra(CrashHandler.EXTRA_LOOP_GUARD, false)

        setContent {
            MaterialTheme {
                Scaffold(
                    containerColor = Color(0xFF070B1A)
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF070B1A))
                            .padding(padding)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 520.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = "Crash warning",
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.size(56.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = if (loopGuard) "LumaBrowser stopped repeatedly" else "LumaBrowser encountered an issue",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF3F6FF)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF111833)),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = reason,
                                    color = Color(0xFFC5CEE8),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            if (loopGuard) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Multiple crashes happened in a short time. Clearing open tabs before restarting is recommended.",
                                    color = Color(0xFFFFB74D),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                            if (!loopGuard) {
                                Button(
                                    onClick = { relaunch(clearTabs = false) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("crash_restart_button"),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7B8BFF))
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Restart LumaBrowser")
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            OutlinedButton(
                                onClick = { relaunch(clearTabs = true) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("crash_clear_restart_button")
                            ) {
                                Text("Clear open tabs and restart", color = Color(0xFFF3F6FF))
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { finishAffinity(); exitProcess(0) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Close app", color = Color(0xFF9BA8CC))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun relaunch(clearTabs: Boolean) {
        if (clearTabs) {
            CrashHandler.markClearTabsNextLaunch(this)
        }
        CrashHandler.resetCrashCounter(this)
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(launch)
        finish()
        exitProcess(0)
    }
}
