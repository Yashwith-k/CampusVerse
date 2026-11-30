package com.example.campusverse

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.campusverse.ui.theme.CampusVerseTheme

enum class AppScreen {
    HOME, RECORDER, SAVED, STUDENT, MAP, AR
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Every screen has a dark blue header or camera view behind the status
        // bar, so keep the status bar icons light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        setContent {
            CampusVerseTheme {
                CampusVerseApp()
            }
        }
    }
}

@Composable
fun CampusVerseApp() {

    var currentScreen by remember { mutableStateOf(AppScreen.HOME) }
    var selectedARRoute by remember { mutableStateOf<RoutePathResult?>(null) }

    BackHandler(enabled = currentScreen != AppScreen.HOME) {
        currentScreen = AppScreen.HOME
    }

    when (currentScreen) {

        AppScreen.HOME -> HomeScreen(
            onRecorderClick = { currentScreen = AppScreen.RECORDER },
            onStudentClick = { currentScreen = AppScreen.STUDENT },
            onSavedClick = { currentScreen = AppScreen.SAVED },
            onMapClick = { currentScreen = AppScreen.MAP },
            onARClick = { currentScreen = AppScreen.AR }
        )

        AppScreen.RECORDER -> RouteRecorderScreen(
            onBack = { currentScreen = AppScreen.HOME }
        )

        AppScreen.SAVED -> SavedRoutesScreen(
            onBack = { currentScreen = AppScreen.HOME }
        )

        AppScreen.STUDENT -> StudentScreen(
            onBack = { currentScreen = AppScreen.HOME },
            onStartARNavigation = { route ->
                selectedARRoute = route
                currentScreen = AppScreen.AR
            }
        )

        AppScreen.MAP -> CampusMapScreen(
            onBack = { currentScreen = AppScreen.HOME }
        )

        AppScreen.AR -> ARNavigationScreen(
            route = selectedARRoute,
            onBack = { currentScreen = AppScreen.HOME }
        )
    }
}
