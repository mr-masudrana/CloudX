package com.cloudx.mrx.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.ui.graphics.vector.ImageVector

enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    Home("home", "Home", Icons.Filled.Home),
    Files("files", "Files", Icons.Filled.Folder),
    Gallery("gallery", "Gallery", Icons.Filled.PhotoLibrary),
    Storage("storage", "Storage", Icons.Filled.Storage),
    Settings("settings", "Settings", Icons.Filled.Settings)
}