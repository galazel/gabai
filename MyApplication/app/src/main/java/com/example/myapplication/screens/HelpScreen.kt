package com.example.myapplication.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HelpScreen(
    onNavigate: (String) -> Unit
) {
    Scaffold(
        bottomBar = {
            BottomNavBar(currentRoute = "help", onNavigate = onNavigate)
        },
        containerColor = Color(0xFFF7F8F6)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp)
        ) {
            Text(
                text = "Help & Support",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1B3B2B)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFFFF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Frequently Asked Questions", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF1B3B2B))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "• How to pair smart glasses?\n• How to monitor live trip tracking?\n• What to do in case of Emergency SOS?", fontSize = 14.sp, color = Color.Gray)
                }
            }
        }
    }
}
