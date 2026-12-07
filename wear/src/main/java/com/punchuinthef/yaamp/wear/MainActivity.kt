package com.punchuinthef.yaamp.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { WelcomeScreen() } }
    }
}

@Composable
private fun WelcomeScreen() {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(36.dp).background(Color(0xFFA9BDF5), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("▶", color = Color(0xFF18223A), fontSize = 18.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text("YAAMP", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Hello, Wear OS!", color = Color.LightGray, fontSize = 13.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("W001", color = Color.Gray, fontSize = 11.sp)
    }
}
