package com.example.myapplication.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class TripItem(
    val name: String,
    val location: String,
    val status: String
)

@Composable
fun PlannedTripsScreen(
    onNavigateToTracking: () -> Unit,
    onNavigate: (String) -> Unit
) {
    var showCreateModal by remember { mutableStateOf(false) }
    var tripName by remember { mutableStateOf("") }
    var tripLocation by remember { mutableStateOf("") }
    val tripsList = remember {
        mutableStateListOf(
            TripItem("Going to school", "Ibo Relocation Site", "Your child is on the way."),
            TripItem("Going to school", "Ibo Relocation Site", "Your child is on the way."),
            TripItem("Going to school", "Ibo Relocation Site", "Your child is on the way.")
        )
    }

    Scaffold(
        bottomBar = {
            BottomNavBar(currentRoute = "child_profile", onNavigate = onNavigate)
        },
        containerColor = Color(0xFFF7F8F6)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                Text(
                    text = "Planned Trips",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1B3B2B)
                )

                Spacer(modifier = Modifier.height(16.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(tripsList) { trip ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onNavigateToTracking)
                        ) {
                            Column {
                                // Map / header preview box
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(100.dp)
                                        .background(Color(0xFFE5E7EB))
                                )

                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = trip.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = Color(0xFF1B3B2B)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.LocationOn,
                                            contentDescription = null,
                                            tint = Color.Gray,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = trip.location,
                                            fontSize = 13.sp,
                                            color = Color.Gray
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = trip.status,
                                        fontSize = 12.sp,
                                        color = Color(0xFF4A7C59),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Add trip card button at the bottom of the list
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFFE5E7EB)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp)
                                .clickable { showCreateModal = true },
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add trip",
                                    tint = Color(0xFF4B5563),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Create Planned Trip Modal
            if (showCreateModal) {
                AlertDialog(
                    onDismissRequest = { showCreateModal = false },
                    title = {
                        Text(
                            text = "Create planned trip",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color(0xFF1B3B2B)
                        )
                    },
                    text = {
                        Column {
                            Text(
                                text = "Please input the name and the location of the trip",
                                fontSize = 13.sp,
                                color = Color.Gray
                            )
                            Spacer(modifier = Modifier.height(16.dp))

                            Text(text = "Name", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = tripName,
                                onValueChange = { tripName = it },
                                placeholder = { Text("going to school") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true
                            )

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(text = "Location", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = tripLocation,
                                onValueChange = { tripLocation = it },
                                placeholder = { Text("location") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                singleLine = true
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (tripName.isNotBlank()) {
                                    tripsList.add(TripItem(tripName, tripLocation.ifBlank { "Ibo Relocation Site" }, "Your child is on the way."))
                                    tripName = ""
                                    tripLocation = ""
                                    showCreateModal = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B5CF6)), // Purple color from Figma modal confirm
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Confirm", color = Color.White)
                        }
                    },
                    dismissButton = {
                        OutlinedButton(
                            onClick = { showCreateModal = false },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Cancel", color = Color.Gray)
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = Color.White
                )
            }
        }
    }
}
