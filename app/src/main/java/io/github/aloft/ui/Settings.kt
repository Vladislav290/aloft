package io.github.aloft.ui

import android.app.LocaleManager
import android.content.Intent
import android.net.Uri
import android.os.LocaleList
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.aloft.R
import io.github.aloft.data.Look
import io.github.aloft.data.ThemeMode
import io.github.aloft.scene.Demo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet(
    token: String,
    onToken: (String) -> Unit,
    rainAlerts: Boolean,
    onRainAlerts: (Boolean) -> Unit,
    look: Look,
    onLook: (Look) -> Unit,
    demo: Demo,
    onDemo: (Demo) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(token) }
    ModalBottomSheet(
        onDismissRequest = {
            if (draft != token) onToken(draft)
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall)

            Section(stringResource(R.string.look))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    FilterChip(selected = look.theme == m, onClick = { onLook(look.copy(theme = m)) }, label = { Text(stringResource(themeLabel(m))) })
                }
            }
            if (look.theme == ThemeMode.AMOLED) {
                Text(stringResource(R.string.amoled_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Section(stringResource(R.string.smoothness))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Look.FPS.forEach { n ->
                    FilterChip(selected = look.fps == n, onClick = { onLook(look.copy(fps = n)) }, label = { Text(stringResource(R.string.fps, n)) })
                }
            }
            // What the screen really runs at, which the phone may cap below the choice.
            val hz by produceState(0, look.fps) {
                while (true) {
                    value = context.display.refreshRate.roundToInt()
                    delay(1000)
                }
            }
            Text(
                stringResource(if (hz > 0 && hz < look.fps) R.string.screen_hz_capped else R.string.screen_hz, hz),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(Modifier.fillMaxWidth().clickable { onLook(look.copy(haptics = !look.haptics)) }, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.haptics), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = look.haptics, onCheckedChange = { onLook(look.copy(haptics = it)) })
            }

            Section(stringResource(R.string.language))
            // Android keeps the choice per app and restarts the screen in the new language.
            val locales = context.getSystemService(LocaleManager::class.java)
            val chosen = locales.applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to stringResource(R.string.language_system), "en" to "English", "ru" to "Русский").forEach { (tag, label) ->
                    FilterChip(
                        selected = chosen == tag,
                        onClick = { locales.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag) },
                        label = { Text(label) },
                    )
                }
            }

            Section(stringResource(R.string.scene))
            Text(stringResource(R.string.scene_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Demo.entries.forEach { d ->
                    FilterChip(selected = d == demo, onClick = { onDemo(d) }, label = { Text(stringResource(demoLabel(d))) })
                }
            }

            Section(stringResource(R.string.notifications))
            Row(Modifier.fillMaxWidth().clickable { onRainAlerts(!rainAlerts) }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.rain_alerts), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.rain_alerts_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = rainAlerts, onCheckedChange = onRainAlerts)
            }

            Section(stringResource(R.string.flyover_3d))
            Text(stringResource(R.string.token_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.trim() },
                label = { Text(stringResource(R.string.token_label)) },
                placeholder = { Text("pk.eyJ1Ijoi…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                isError = draft.isNotEmpty() && !draft.startsWith("pk."),
                supportingText = {
                    if (draft.isNotEmpty() && !draft.startsWith("pk.")) Text(stringResource(R.string.token_public_only))
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.token_get),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.clickable {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://account.mapbox.com/access-tokens/")))
                }.padding(vertical = 6.dp),
            )

            Section(stringResource(R.string.about))
            Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Section(text: String) {
    Spacer(Modifier.height(8.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

private fun themeLabel(m: ThemeMode) = when (m) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
    ThemeMode.AMOLED -> R.string.theme_amoled
}

private fun demoLabel(d: Demo) = when (d) {
    Demo.AUTO -> R.string.demo_auto
    Demo.CLEAR -> R.string.sky_clear
    Demo.CLOUDY -> R.string.sky_cloudy
    Demo.RAIN -> R.string.sky_rain
    Demo.STORM -> R.string.sky_storm
    Demo.SNOW -> R.string.sky_snow
    Demo.FOG -> R.string.sky_fog
    Demo.SUNSET -> R.string.demo_sunset
    Demo.NIGHT -> R.string.demo_night
}
