package org.radiotube.ghvisualize.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.radiotube.ghvisualize.android.ui.AppTheme
import org.radiotube.ghvisualize.android.ui.DraftEditor
import org.radiotube.ghvisualize.android.ui.DraftScreen
import org.radiotube.ghvisualize.android.ui.DraftsScreen
import org.radiotube.ghvisualize.android.ui.HomeScreen
import org.radiotube.ghvisualize.android.ui.ItemScreen
import org.radiotube.ghvisualize.android.ui.Page
import org.radiotube.ghvisualize.android.ui.PairingScreen
import org.radiotube.ghvisualize.android.ui.RepoScreen
import org.radiotube.ghvisualize.android.ui.ReposScreen
import org.radiotube.ghvisualize.android.ui.ScannerScreen
import org.radiotube.ghvisualize.android.ui.SettingsScreen
import org.radiotube.ghvisualize.android.ui.UnreadableScreen

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App(model) } }
    }
}

@Composable
private fun App(model: AppViewModel) {
    val ui by model.ui.collectAsStateWithLifecycle()
    // Poll only while the app is on screen.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.startPolling() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.stopPolling() }
    BackHandler(enabled = ui.stack.size > 1) { model.back() }
    val screens = rememberSaveableStateHolder()
    when {
        ui.unreadable != null -> UnreadableScreen(ui, model)
        !ui.loaded -> Page("ghvisualize", ui, model, top = true) { Text("Loading…") }
        // What is typed and chosen is kept apart for each desktop: a text
        // never gets to another one, and is still there on coming back.
        else -> screens.SaveableStateProvider(ui.desktop?.id.orEmpty()) { Screen(ui, model) }
    }
}

@Composable
private fun Screen(ui: UiState, model: AppViewModel) {
    val desktop = ui.desktop
    val route = ui.route
    // A text that is restored goes back to the screen where it was typed.
    key(route) {
        when {
            route == Route.Pairing -> PairingScreen(ui, model)
            route == Route.Scanner -> ScannerScreen(onCode = model::codeEntered, onBack = { model.back() })
            route == Route.Settings -> SettingsScreen(ui, model)
            // The others are about the open desktop.
            route == Route.Home || desktop == null -> HomeScreen(ui, model)
            route is Route.Item -> ItemScreen(ui, model, desktop, route.key)
            route == Route.Repos -> ReposScreen(ui, model, desktop)
            route is Route.Repo -> RepoScreen(ui, model, desktop, route.path)
            route == Route.Drafts -> DraftsScreen(ui, model, desktop)
            route is Route.Draft -> DraftScreen(ui, model, desktop, route.key)
            route is Route.EditDraft -> DraftEditor(ui, model, desktop, route)
        }
    }
}
