package com.example.myapplication.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.R

@Composable
fun EmergencySosScreen(
    onNavigate: (String) -> Unit
) {
    val scrollState = rememberScrollState()

    Scaffold(
        bottomBar = {
            BottomNavBar(currentRoute = "child_profile", onNavigate = onNavigate)
        },
        containerColor = Color(0xFFF7F8F6)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(24.dp)
        ) {
            Text(
                text = "Emergency SOS Activated",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1B3B2B)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "Emergency Detected", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color(0xFFB91C1C))
                Text(text = "CRITICAL", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFB91C1C))
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Melissa Peters may need immediate assistance.",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF1B3B2B)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Alert Details", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.Gray)
                    Spacer(modifier = Modifier.height(12.dp))

                    // Crash image placeholder
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE5E7EB))
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_logo),
                            contentDescription = "Incident photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "“The smart glasses captured an image that appears to show Melissa falling to the ground while a person nearby is holding what appears to be a firearm. This may indicate a shooting incident. Melissa's condition cannot be determined from the photograph. Immediate assistance may be required.”",
                        fontSize = 13.sp,
                        color = Color(0xFF374151),
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(text = "Today, 10:42 AM", fontSize = 12.sp, color = Color.Gray)
                    Text(text = "Location: Ibo Relocation Site Chuchuh", fontSize = 12.sp, color = Color.Gray)
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}
