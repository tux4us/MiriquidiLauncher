// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.tux4us.miriquidilauncher.R
import io.github.tux4us.miriquidilauncher.weather.AlertKind
import io.github.tux4us.miriquidilauncher.weather.PrecipUnit
import io.github.tux4us.miriquidilauncher.weather.PressureUnit
import io.github.tux4us.miriquidilauncher.weather.SpeedUnit
import io.github.tux4us.miriquidilauncher.weather.TempUnit
import io.github.tux4us.miriquidilauncher.weather.WeatherCardConfig
import io.github.tux4us.miriquidilauncher.weather.WeatherUiState
import io.github.tux4us.miriquidilauncher.weather.WeatherViewModel
import io.github.tux4us.miriquidilauncher.weather.WeatherCard as WeatherCardKind

private val SettingsDialogColor = Color(0xFF141A22)

private val WeatherSwitchColors
    @Composable get() = SwitchDefaults.colors(
        checkedThumbColor = SettingsDialogColor,
        checkedTrackColor = WeatherText,
        uncheckedThumbColor = WeatherText,
        uncheckedTrackColor = Color(0x33FFFFFF),
        uncheckedBorderColor = Color(0x99FFFFFF),
    )

/** Einstellungen der Wetterseite: Einheiten, Karten, Benachrichtigungen, Hintergrund, eigener Server. */
@Composable
internal fun WeatherSettingsDialog(
    state: WeatherUiState,
    viewModel: WeatherViewModel,
    dogsShown: Boolean,
    onServer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var editCards by remember { mutableStateOf(false) }
    var editRadar by remember { mutableStateOf(false) }
    if (editRadar) RadarDialog(viewModel, state.radar.config, onDismiss = { editRadar = false })
    if (editCards) {
        WeatherCardsDialog(state.cards, dogsShown, onSave = viewModel::setCards, onDismiss = { editCards = false })
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setNotify(viewModel.state.value.notify.copy(enabled = true)) else viewModel.onNotifyPermissionDenied()
    }
    fun toggleNotify(on: Boolean) {
        val missing = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        when {
            !on -> viewModel.setNotify(state.notify.copy(enabled = false))
            missing -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> viewModel.setNotify(state.notify.copy(enabled = true))
        }
    }
    val units = state.units
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SettingsDialogColor,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(stringResource(R.string.weather_settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Heading(stringResource(R.string.weather_settings_units))
                ChoiceRow(stringResource(R.string.weather_unit_temp), TempUnit.values().map { it.symbol }, units.temp.ordinal) {
                    viewModel.setUnits(units.copy(temp = TempUnit.values()[it]))
                }
                ChoiceRow(stringResource(R.string.weather_unit_speed), SpeedUnit.values().map { it.symbol }, units.speed.ordinal) {
                    viewModel.setUnits(units.copy(speed = SpeedUnit.values()[it]))
                }
                ChoiceRow(stringResource(R.string.weather_unit_precip), PrecipUnit.values().map { it.symbol }, units.precip.ordinal) {
                    viewModel.setUnits(units.copy(precip = PrecipUnit.values()[it]))
                }
                ChoiceRow(stringResource(R.string.weather_unit_pressure), PressureUnit.values().map { it.symbol }, units.pressure.ordinal) {
                    viewModel.setUnits(units.copy(pressure = PressureUnit.values()[it]))
                }
                Note(stringResource(R.string.weather_units_note))

                CommandButton(onClick = { editCards = true }, color = WeatherText) {
                    Text(stringResource(R.string.weather_settings_cards))
                }

                Heading(stringResource(R.string.weather_radar_title))
                Note(radarSummary(state.radar.config))
                CommandButton(onClick = { editRadar = true }, color = WeatherText) {
                    Text(stringResource(R.string.weather_radar_settings))
                }

                Heading(stringResource(R.string.weather_settings_notify))
                SwitchRow(stringResource(R.string.weather_notify_switch), state.notify.enabled, ::toggleNotify)
                Note(stringResource(R.string.weather_notify_text))
                if (state.notifyPermissionDenied) {
                    Text(stringResource(R.string.weather_notify_denied), color = Color(0xFFFF9E9E), style = MaterialTheme.typography.bodySmall)
                }
                if (state.notify.enabled) {
                    val names = stringArrayResource(R.array.weather_alert_kinds)
                    AlertKind.values().forEach { kind ->
                        CheckRow(names[kind.ordinal], kind in state.notify.kinds) { on ->
                            val kinds = if (on) state.notify.kinds + kind else state.notify.kinds - kind
                            viewModel.setNotify(state.notify.copy(kinds = kinds))
                        }
                    }
                }

                SwitchRow(stringResource(R.string.weather_background_toggle), state.backgroundAnimated, viewModel::setBackgroundAnimated)
                Note(stringResource(R.string.weather_background_hint))

                CommandButton(onClick = onServer, color = WeatherText) {
                    Text(stringResource(R.string.weather_settings_server))
                }
            }
        },
        confirmButton = {
            CommandButton(onClick = onDismiss, color = WeatherText) { Text(stringResource(R.string.weather_close)) }
        },
    )
}

/** Reihenfolge und Sichtbarkeit der Karten; Änderungen gelten erst mit „Speichern“. */
@Composable
private fun WeatherCardsDialog(
    current: WeatherCardConfig,
    dogsShown: Boolean,
    onSave: (WeatherCardConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var config by remember { mutableStateOf(current) }
    val names = stringArrayResource(R.array.weather_card_names)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SettingsDialogColor,
        titleContentColor = WeatherText,
        textContentColor = WeatherText,
        title = { Text(stringResource(R.string.weather_settings_cards)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Note(stringResource(R.string.weather_cards_hint))
                // Die Hunde-Karte steht nur zur Wahl, wenn die Hunde-Scope eingeblendet ist; ihr Platz bleibt erhalten.
                val listed = config.order.filter { dogsShown || it != WeatherCardKind.DOG }
                listed.forEachIndexed { index, card ->
                    val name = names[card.ordinal]
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Checkbox(
                            checked = card !in config.hidden,
                            onCheckedChange = { config = config.toggled(card) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = WeatherText,
                                checkmarkColor = SettingsDialogColor,
                                uncheckedColor = WeatherTextMuted,
                            ),
                        )
                        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = { config = config.moved(card, -1) }, enabled = index > 0) {
                            Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.weather_card_up, name), tint = WeatherText)
                        }
                        IconButton(onClick = { config = config.moved(card, +1) }, enabled = index < listed.lastIndex) {
                            Icon(painterResource(R.drawable.ic_arrow_down), stringResource(R.string.weather_card_down, name), tint = WeatherText)
                        }
                    }
                }
                CommandButton(onClick = { config = WeatherCardConfig() }, color = WeatherText) {
                    Text(stringResource(R.string.weather_cards_reset))
                }
            }
        },
        confirmButton = {
            CommandButton(onClick = { onSave(config); onDismiss() }, color = WeatherText) { Text(stringResource(R.string.weather_save)) }
        },
        dismissButton = {
            CommandButton(onClick = onDismiss, color = WeatherText) { Text(stringResource(R.string.weather_cancel)) }
        },
    )
}

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = WeatherTextMuted)
}

/** Einzelauswahl als Reihe kleiner Felder; das gewählte ist hell hinterlegt und für Screenreader als gewählt markiert. */
@Composable
internal fun ChoiceRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = WeatherTextMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, option ->
                val isSelected = i == selected
                val shape = RoundedCornerShape(10.dp)
                Box(
                    Modifier
                        .clip(shape)
                        .background(if (isSelected) Color(0x40FFFFFF) else Color.Transparent)
                        .border(BorderStroke(1.dp, if (isSelected) WeatherText else Color(0x66FFFFFF)), shape)
                        .semantics { this.selected = isSelected }
                        .clickable(role = Role.RadioButton) { onSelect(i) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(option, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = checked, onCheckedChange = onChange, colors = WeatherSwitchColors)
        Spacer(Modifier.width(12.dp))
        Text(label)
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            onCheckedChange = onChange,
            colors = CheckboxDefaults.colors(checkedColor = WeatherText, checkmarkColor = SettingsDialogColor, uncheckedColor = WeatherTextMuted),
            modifier = Modifier.size(40.dp),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
