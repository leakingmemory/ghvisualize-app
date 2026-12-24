package org.radiotube.ghvisualize.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.radiotube.ghvisualize.android.ui.AppTheme
import org.radiotube.ghvisualize.android.ui.DraftEditor
import org.radiotube.ghvisualize.android.ui.DraftScreen
import org.radiotube.ghvisualize.android.ui.DraftsScreen
import org.radiotube.ghvisualize.android.ui.HomeScreen
import org.radiotube.ghvisualize.android.ui.ItemScreen
import org.radiotube.ghvisualize.android.ui.PairingScreen
import org.radiotube.ghvisualize.android.ui.RepoScreen
import org.radiotube.ghvisualize.android.ui.ReposScreen
import org.radiotube.ghvisualize.android.ui.ScannerScreen
import org.radiotube.ghvisualize.android.ui.SettingsScreen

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
    when (val route = ui.route) {
        Route.Home -> HomeScreen(ui, model)
        Route.Pairing -> PairingScreen(ui, model)
        Route.Scanner -> ScannerScreen(onCode = model::codeEntered, onBack = { model.back() })
        Route.Settings -> SettingsScreen(ui, model)
        is Route.Item -> ItemScreen(ui, model, route.key)
        Route.Repos -> ReposScreen(ui, model)
        is Route.Repo -> RepoScreen(ui, model, route.path)
        Route.Drafts -> DraftsScreen(ui, model)
        is Route.Draft -> DraftScreen(ui, model, route.key)
        is Route.EditDraft -> DraftEditor(ui, model, route)
    }
}
