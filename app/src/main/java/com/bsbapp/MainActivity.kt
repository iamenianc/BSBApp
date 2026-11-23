package com.bsbapp

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.bsbapp.ui.library.LibraryScreen
import com.bsbapp.ui.navigation.AppRoute
import com.bsbapp.ui.navigation.ColophonRoute
import com.bsbapp.ui.navigation.LibraryRoute
import com.bsbapp.ui.navigation.PickerRoute
import com.bsbapp.ui.navigation.ReaderRoute
import com.bsbapp.ui.navigation.SearchRoute
import com.bsbapp.ui.navigation.SettingsRoute
import com.bsbapp.ui.picker.PickerScreen
import com.bsbapp.ui.reader.HingePosture
import com.bsbapp.ui.reader.ReaderScreen
import com.bsbapp.ui.reader.ReaderViewModel
import com.bsbapp.ui.search.SearchScreen
import com.bsbapp.ui.settings.ColophonScreen
import com.bsbapp.ui.settings.SettingsScreen
import com.bsbapp.ui.theme.BsbAppTheme
import com.bsbapp.ui.theme.LocalBsbPalette
import kotlinx.coroutines.flow.MutableSharedFlow
import org.koin.androidx.compose.koinViewModel

class MainActivity : ComponentActivity() {

    private val volumeKeyEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    @Volatile
    private var interceptVolumeKeys: Boolean = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (interceptVolumeKeys && (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val delta = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1
                volumeKeyEvents.tryEmit(delta)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val readerViewModel: ReaderViewModel = koinViewModel()
            val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()

            // Observe Jetpack WindowManager FoldingFeature for Galaxy Z Flip 6 Tabletop Flex Mode (Refinement 7.2)
            var hingePosture by remember { mutableStateOf(HingePosture()) }
            LaunchedEffect(Unit) {
                WindowInfoTracker.getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity)
                    .collect { layoutInfo ->
                        val fold = layoutInfo.displayFeatures
                            .filterIsInstance<FoldingFeature>()
                            .firstOrNull()
                        hingePosture = if (
                            fold != null &&
                            fold.state == FoldingFeature.State.HALF_OPENED &&
                            fold.orientation == FoldingFeature.Orientation.HORIZONTAL
                        ) {
                            HingePosture(
                                isTabletopHalfOpened = true,
                                topHalfHeightPx = fold.bounds.top,
                                hingeHeightPx = fold.bounds.height(),
                            )
                        } else if (
                            fold != null &&
                            fold.orientation == FoldingFeature.Orientation.VERTICAL
                        ) {
                            HingePosture(
                                isTabletopHalfOpened = false,
                                isVerticalFold = true,
                                hingeWidthPx = fold.bounds.width(),
                            )
                        } else {
                            HingePosture()
                        }
                    }
            }

            BsbAppTheme(settings = readerState.settings) {
                val palette = LocalBsbPalette.current

                // Jetpack Navigation 3: developer-owned SnapshotStateList back stack
                // Launches straight to ReaderRoute (Rule 13: zero splash/dashboard)
                val backStack = remember { mutableStateListOf<AppRoute>(ReaderRoute) }
                val isOnReader = backStack.lastOrNull() is ReaderRoute

                val canTurnWithVolumeKeys = isOnReader &&
                    readerState.settings.volumeKeyPageTurn &&
                    readerState.noteEditor == null &&
                    readerState.activeSelection == null &&
                    readerState.referenceSheet == null &&
                    !readerState.displaySheetVisible

                SideEffect {
                    interceptVolumeKeys = canTurnWithVolumeKeys
                }

                // True Fullscreen Immersion: hide Android system status & nav bars whenever reading
                // with chrome dissolved so Portrait & Landscape are 100% distraction-free Scripture.
                val immersiveFullscreen = isOnReader &&
                    !readerState.chromeVisible &&
                    !readerState.displaySheetVisible &&
                    readerState.activeSelection == null &&
                    readerState.referenceSheet == null &&
                    readerState.noteEditor == null

                LaunchedEffect(palette.isDark) {
                    val barStyle = if (palette.isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                LaunchedEffect(immersiveFullscreen) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (immersiveFullscreen) {
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                }

                fun popRoute() {
                    if (backStack.size > 1) {
                        backStack.removeAt(backStack.lastIndex)
                    }
                }

                NavDisplay(
                    backStack = backStack,
                    onBack = { popRoute() },
                    entryProvider = { route ->
                        when (route) {
                            is ReaderRoute -> NavEntry(route) {
                                ReaderScreen(
                                    uiState = readerState,
                                    isImmersive = immersiveFullscreen,
                                    hingePosture = hingePosture,
                                    volumeKeyEvents = volumeKeyEvents,
                                    onOpenPicker = {
                                        backStack.add(
                                            PickerRoute(
                                                currentBookId = readerState.currentBook?.id ?: 1,
                                                currentChapter = readerState.currentChapter,
                                            )
                                        )
                                    },
                                    onOpenSearch = {
                                        backStack.add(
                                            SearchRoute(
                                                currentBookId = readerState.currentBook?.id ?: 1,
                                                currentBookName = readerState.currentBook?.name ?: "",
                                            )
                                        )
                                    },
                                    onOpenLibrary = { backStack.add(LibraryRoute(0)) },
                                    onOpenSettings = { backStack.add(SettingsRoute) },
                                    viewModel = readerViewModel,
                                )
                            }

                            is PickerRoute -> NavEntry(route) {
                                PickerScreen(
                                    currentBookId = route.currentBookId,
                                    currentChapter = route.currentChapter,
                                    fontChoice = readerState.settings.fontChoice,
                                    onNavigateToPassage = { bookId, ch, v ->
                                        popRoute()
                                        readerViewModel.jumpToPassage(bookId, ch, v, pushBackStack = true)
                                    },
                                    onClose = { popRoute() },
                                )
                            }

                            is SearchRoute -> NavEntry(route) {
                                SearchScreen(
                                    currentBookId = route.currentBookId,
                                    currentBookName = route.currentBookName,
                                    fontChoice = readerState.settings.fontChoice,
                                    onJumpToResult = { bookId, ch, v ->
                                        popRoute()
                                        readerViewModel.jumpToPassage(bookId, ch, v, pushBackStack = true)
                                    },
                                    onClose = { popRoute() },
                                )
                            }

                            is LibraryRoute -> NavEntry(route) {
                                LibraryScreen(
                                    initialTab = route.initialTab,
                                    currentBookId = readerState.currentBook?.id ?: 1,
                                    currentChapter = readerState.currentChapter,
                                    currentVerse = readerState.currentVerse,
                                    fontChoice = readerState.settings.fontChoice,
                                    onJumpToPassage = { bookId, ch, v ->
                                        popRoute()
                                        readerViewModel.jumpToPassage(bookId, ch, v, pushBackStack = true)
                                    },
                                    onClose = { popRoute() },
                                )
                            }

                            is SettingsRoute -> NavEntry(route) {
                                SettingsScreen(
                                    settings = readerState.settings,
                                    readerViewModel = readerViewModel,
                                    onOpenColophon = { backStack.add(ColophonRoute) },
                                    onClose = { popRoute() },
                                )
                            }

                            is ColophonRoute -> NavEntry(route) {
                                ColophonScreen(
                                    fontChoice = readerState.settings.fontChoice,
                                    onBack = { popRoute() },
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}
