package com.example.campusverse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.campusverse.ui.theme.Amber
import com.example.campusverse.ui.theme.Brand
import com.example.campusverse.ui.theme.InkMuted
import com.example.campusverse.ui.theme.InkStrong
import com.example.campusverse.ui.theme.Surface0
import com.example.campusverse.ui.theme.Teal
import com.example.campusverse.ui.theme.Violet

@Composable
fun HomeScreen(
    onRecorderClick: () -> Unit,
    onStudentClick: () -> Unit,
    onSavedClick: () -> Unit,
    onMapClick: () -> Unit,
    onARClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Surface0)
            .verticalScroll(rememberScrollState())
    ) {
        // Hero
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                .background(HeroBrush)
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.16f)
                ) {
                    Text(
                        "CMRIT",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "CampusVerse",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "Find your way around campus with live AR guidance.",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionLabel("For students")

            FeatureCard(
                emoji = "🧭",
                title = "AR Navigation",
                description = "Pick a destination and follow arrows on your camera view.",
                color = Teal,
                highlight = true,
                onClick = onStudentClick
            )

            FeatureCard(
                emoji = "🗺️",
                title = "Campus Map",
                description = "See recorded campus routes on Google Maps.",
                color = Brand,
                onClick = onMapClick
            )

            Spacer(Modifier.height(4.dp))
            SectionLabel("Admin tools")

            FeatureCard(
                emoji = "📍",
                title = "Route Recorder",
                description = "Walk a path and record it as a campus route.",
                color = Brand,
                onClick = onRecorderClick
            )

            FeatureCard(
                emoji = "📂",
                title = "Saved Routes",
                description = "Review and manage the routes you've recorded.",
                color = Violet,
                onClick = onSavedClick
            )

            Spacer(Modifier.height(4.dp))
            SectionLabel("Diagnostics")

            FeatureCard(
                emoji = "📷",
                title = "AR Camera Test",
                description = "Check that AR works on this device.",
                color = Amber,
                onClick = onARClick
            )

            Text(
                "CampusVerse · CMRIT",
                color = InkMuted,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
fun FeatureCard(
    emoji: String,
    title: String,
    description: String,
    color: Color,
    onClick: () -> Unit,
    highlight: Boolean = false
) {
    CVCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(if (highlight) 56.dp else 48.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(emoji, fontSize = if (highlight) 28.sp else 24.sp)
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    color = InkStrong,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (highlight) 19.sp else 17.sp
                )
                Text(description, color = InkMuted, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(8.dp))
            Text("›", color = color, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
    }
}
