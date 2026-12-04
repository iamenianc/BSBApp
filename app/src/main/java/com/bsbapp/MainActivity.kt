package com.bsbapp

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.graphics.toArgb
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
import com.bsbapp.ui.picker.BookPickerEdgeDrawer
import com.bsbapp.ui.picker.PickerScreen
import com.bsbapp.ui.picker.PickerViewModel
import com.bsbapp.ui.reader.HingePosture
import com.bsbapp.ui.reader.ReaderScreen
import com.bsbapp.ui.reader.ReaderViewModel
import com.bsbapp.ui.search.SearchScreen
import com.bsbapp.ui.settings.ColophonScreen
import com.bsbapp.ui.settings.SettingsScreen
import com.bsbapp.ui.theme.BsbAppTheme
import com.bsbapp.ui.theme.LocalBsbPalette
import com.bsbapp.ui.theme.LocalInstantCutMotion
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

        // Frame-0 dark/light launch background sync (Polish #12):
        // Prevents a cream flash when the user chose SoftCharcoal / AmoledDark during daytime mode.
        val launchPrefs = getSharedPreferences(LAUNCH_PREFS_NAME, Context.MODE_PRIVATE)
        if (launchPrefs.contains(KEY_PAPER_ARGB)) {
            window.decorView.setBackgroundColor(launchPrefs.getInt(KEY_PAPER_ARGB, Color.TRANSPARENT))
        }

        setContent {
            val readerViewModel: ReaderViewModel = koinViewModel()
            val pickerViewModel: PickerViewModel = koinViewModel()
            val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()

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
                val instantCut = LocalInstantCutMotion.current

                // Keep window decorView background & synchronous frame-0 launch cache synced with active paper palette.
                // Guard on readerState.isReady so frame-0 default WarmCream never flashes over a cached dark launch background.
                LaunchedEffect(readerState.isReady, palette.paper, palette.isDark) {
                    if (!readerState.isReady) return@LaunchedEffect
                    val paperArgb = palette.paper.toArgb()
                    window.decorView.setBackgroundColor(paperArgb)
                    launchPrefs.edit().putInt(KEY_PAPER_ARGB, paperArgb).apply()

                    val barStyle = if (palette.isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                // Apply screen brightness override at Activity level so SettingsScreen slider updates live
                LaunchedEffect(readerState.settings.brightnessOverride) {
                    val lp = window.attributes
                    lp.screenBrightness = if (readerState.settings.brightnessOverride < 0f) {
                        android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    } else {
                        readerState.settings.brightnessOverride.coerceIn(0.05f, 1.0f)
                    }
                    window.attributes = lp
                }

                // Jetpack Navigation 3: saveable SnapshotStateList back stack (survives uiMode/fontScale recreation)
                // Launches straight to ReaderRoute (Rule 13: zero splash/dashboard)
                val backStack = rememberSaveable(
                    saver = listSaver(
                        save = { list -> list.map { Json.encodeToString<AppRoute>(it) } },
                        restore = { saved ->
                            saved.mapNotNull { runCatching { Json.decodeFromString<AppRoute>(it) }.getOrNull() }
                                .ifEmpty { listOf(ReaderRoute) }
                                .toMutableStateList()
                        },
                    )
                ) { mutableStateListOf<AppRoute>(ReaderRoute) }
                val isOnReader = backStack.lastOrNull() is ReaderRoute
                var pickerDrawerOpen by rememberSaveable { mutableStateOf(false) }

                fun pushRoute(route: AppRoute) {
                    if (backStack.lastOrNull()?.let { it::class == route::class } == true) return
                    pickerDrawerOpen = false
                    backStack.add(route)
                }

                val canEdgeSwipePicker = isOnReader &&
                    readerState.noteEditor == null &&
                    readerState.referenceSheet == null &&
                    !readerState.displaySheetVisible &&
                    readerState.activeSelection == null

                val canTurnWithVolumeKeys = isOnReader &&
                    !pickerDrawerOpen &&
                    readerState.settings.volumeKeyPageTurn &&
                    readerState.noteEditor == null &&
                    readerState.activeSelection == null &&
                    readerState.referenceSheet == null &&
                    !readerState.displaySheetVisible

                SideEffect {
                    interceptVolumeKeys = canTurnWithVolumeKeys
                }

                val immersiveFullscreen = isOnReader &&
                    !pickerDrawerOpen &&
                    !readerState.chromeVisible &&
                    !readerState.displaySheetVisible &&
                    readerState.activeSelection == null &&
                    readerState.referenceSheet == null &&
                    readerState.noteEditor == null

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

                // Editorial NavDisplay transitions honoring LocalInstantCutMotion (E-Ink / Reduced Motion — Polish #12)
                NavDisplay(
                    backStack = backStack,
                    onBack = { popRoute() },
                    transitionSpec = {
                        if (instantCut) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 28 }) togetherWith
                                fadeOut(tween(150))
                        }
                    },
                    popTransitionSpec = {
                        if (instantCut) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(tween(180)) togetherWith
                                (fadeOut(tween(170)) + slideOutVertically(tween(190)) { it / 28 })
                        }
                    },
                    predictivePopTransitionSpec = {
                        if (instantCut) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            fadeIn(tween(180)) togetherWith
                                (fadeOut(tween(170)) + slideOutVertically(tween(190)) { it / 28 })
                        }
                    },
                    entryProvider = { route ->
                        when (route) {
                            is ReaderRoute -> NavEntry(route) {
                                BookPickerEdgeDrawer(
                                    isOpen = pickerDrawerOpen,
                                    edgeSwipeEnabled = canEdgeSwipePicker,
                                    onOpenChange = { pickerDrawerOpen = it },
                                    drawerContent = { closeDrawer ->
                                        PickerScreen(
                                            currentBookId = readerState.currentBook?.id ?: 1,
                                            currentChapter = readerState.currentChapter,
                                            fontChoice = readerState.settings.fontChoice,
                                            onNavigateToPassage = { bookId, ch, v ->
                                                closeDrawer()
                                                readerViewModel.jumpToPassage(bookId, ch, v, pushBackStack = true)
                                            },
                                            onClose = closeDrawer,
                                            viewModel = pickerViewModel,
                                        )
                                    },
                                ) {
                                    ReaderScreen(
                                        uiState = readerState,
                                        isImmersive = immersiveFullscreen,
                                        hingePosture = hingePosture,
                                        volumeKeyEvents = volumeKeyEvents,
                                        onOpenPicker = { pickerDrawerOpen = true },
                                        onOpenSearch = {
                                            pushRoute(
                                                SearchRoute(
                                                    currentBookId = readerState.currentBook?.id ?: 1,
                                                    currentBookName = readerState.currentBook?.name ?: "",
                                                )
                                            )
                                        },
                                        onOpenLibrary = { pushRoute(LibraryRoute(0)) },
                                        onOpenSettings = { pushRoute(SettingsRoute) },
                                        viewModel = readerViewModel,
                                    )
                                }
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
                                    viewModel = pickerViewModel,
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
                                    onOpenColophon = { pushRoute(ColophonRoute) },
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

    companion object {
        private const val LAUNCH_PREFS_NAME = "bsb_launch_theme"
        private const val KEY_PAPER_ARGB = "paper_argb"
    }
}
