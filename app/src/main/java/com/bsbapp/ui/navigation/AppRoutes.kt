package com.bsbapp.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Jetpack Navigation 3 routes owned directly by a SnapshotStateList back stack.
 */
@Serializable
sealed interface AppRoute : NavKey

@Serializable
data object ReaderRoute : AppRoute

@Serializable
data class PickerRoute(
    val currentBookId: Int,
    val currentChapter: Int,
) : AppRoute

@Serializable
data class SearchRoute(
    val currentBookId: Int = 0,
    val currentBookName: String = "",
) : AppRoute

@Serializable
data class LibraryRoute(
    val initialTab: Int = 0,
) : AppRoute

@Serializable
data object SettingsRoute : AppRoute

@Serializable
data object ColophonRoute : AppRoute
