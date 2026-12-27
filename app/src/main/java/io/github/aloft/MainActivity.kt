package io.github.aloft

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aloft.data.LoadState
import io.github.aloft.data.Repository
import io.github.aloft.scene.Demo
import io.github.aloft.ui.AloftTheme
import io.github.aloft.ui.CitySearchSheet
import io.github.aloft.ui.FlyoverScreen
import io.github.aloft.ui.HomeScreen
import io.github.aloft.ui.Mood
import io.github.aloft.ui.SettingsSheet
import io.github.aloft.widget.Widgets
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        Updates.start(this, intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) Updates.start(this)
        val repo = Repository.get(this)

        setContent {
            val snapshot by repo.snapshot.collectAsStateWithLifecycle()
            var demo by rememberSaveable { mutableStateOf(Demo.AUTO) }
            val current = snapshot?.forecast?.current
            val look by repo.look.collectAsStateWithLifecycle()
            // Asks the display for the chosen rate; the system's own limit still has the last word.
            LaunchedEffect(look.fps) {
                window.attributes = window.attributes.apply { preferredRefreshRate = look.fps.coerceAtLeast(60).toFloat() }
            }
            AloftTheme(Mood.of(demo) ?: current?.let { Mood.of(it.sky, it.isDay) } ?: Mood.CLOUDY, look) {
                val state by repo.state.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                var granted by rememberSaveable { mutableStateOf(hasLocation()) }
                var settings by rememberSaveable { mutableStateOf(false) }
                var search by rememberSaveable { mutableStateOf(false) }
                var flyover by rememberSaveable { mutableStateOf(false) }
                var token by rememberSaveable { mutableStateOf(repo.mapboxToken) }
                var rainAlerts by rememberSaveable { mutableStateOf(repo.rainAlerts) }

                val refresh = { force: Boolean ->
                    scope.launch {
                        repo.refresh(locate = granted, force = force)
                        Widgets.updateAll(applicationContext)
                    }
                    Unit
                }
                val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    granted = it
                    if (it) {
                        scope.launch {
                            repo.useDeviceLocation()
                            Widgets.updateAll(applicationContext)
                        }
                    }
                }
                val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    rainAlerts = it
                    repo.rainAlerts = it
                }

                // Also on coming back, e.g. from the location settings.
                LifecycleResumeEffect(Unit) {
                    granted = hasLocation()
                    if (granted || repo.hasLocation) refresh(false)
                    onPauseOrDispose { }
                }

                AnimatedContent(flyover, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { fly ->
                    val snap = snapshot
                    if (fly && snap != null) {
                        FlyoverScreen(
                            token = token,
                            lat = repo.position?.first ?: snap.forecast.lat,
                            lon = repo.position?.second ?: snap.forecast.lon,
                            name = snap.place?.name ?: "",
                            countryCode = snap.place?.countryCode,
                            forecast = snap.forecast,
                            demo = demo,
                            onClose = { flyover = false },
                        )
                    } else {
                        HomeScreen(
                            snapshot = snap,
                            refreshing = state == LoadState.Loading && snap != null,
                            error = (state as? LoadState.Failed)?.reason,
                            demo = demo,
                            needsPermission = !granted && !repo.hasLocation,
                            hasToken = token.startsWith("pk."),
                            onRefresh = { refresh(true) },
                            onAskLocation = { askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION) },
                            onSettings = { settings = true },
                            onFlyover = { if (token.startsWith("pk.")) flyover = true else settings = true },
                            onSearch = { search = true },
                            onLocationSettings = { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                        )
                    }
                }

                if (search) {
                    CitySearchSheet(
                        manual = repo.manual,
                        onPick = { city ->
                            search = false
                            scope.launch {
                                repo.choose(city)
                                Widgets.updateAll(applicationContext)
                            }
                        },
                        onMyLocation = {
                            search = false
                            if (!granted) {
                                askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            } else {
                                scope.launch {
                                    repo.useDeviceLocation()
                                    Widgets.updateAll(applicationContext)
                                }
                            }
                        },
                        onDismiss = { search = false },
                    )
                }

                if (settings) {
                    SettingsSheet(
                        token = token,
                        onToken = {
                            token = it
                            repo.mapboxToken = it
                        },
                        rainAlerts = rainAlerts,
                        onRainAlerts = { on ->
                            if (on && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                rainAlerts = on
                                repo.rainAlerts = on
                            }
                        },
                        look = look,
                        onLook = repo::setLook,
                        demo = demo,
                        onDemo = { demo = it },
                        onDismiss = { settings = false },
                    )
                }
            }
        }
    }

    private fun hasLocation() =
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
