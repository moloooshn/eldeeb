package com.mohamedsaad.eldeeb.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import kotlin.math.roundToInt
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedsaad.eldeeb.R
import com.mohamedsaad.eldeeb.engine.EngineState
import com.mohamedsaad.eldeeb.files.FileSaver
import com.mohamedsaad.eldeeb.settings.LocaleController
import com.mohamedsaad.eldeeb.settings.SpeedSettings

/**
 * Settings, as an index of eight rows in four groups, each row opening its own page.
 *
 * Nothing behind a row is new: every switch, stepper and choice is the control that was on the
 * flat settings screen, with the same value and the same store. What changed is that the screen
 * now says what it holds instead of showing all of it at once.
 */
@Composable
fun SettingsScreen(
    settings: SpeedSettings,
    state: EngineState,
    onChange: (SpeedSettings) -> Unit,
    onBack: () -> Unit,
    onOpenVip: () -> Unit,
    ytDlpVersion: String = "",
    ytDlpCurrent: Boolean = false,
    onUpdateYtDlp: () -> Unit = {},
    startPage: SettingsPage = SettingsPage.Index,
) {
    var page by remember { mutableStateOf(startPage) }

    BackHandler {
        if (page == SettingsPage.Index) onBack() else page = SettingsPage.Index
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        if (page == SettingsPage.Index) {
            SettingsIndex(
                state = state,
                onOpen = { page = it },
                onOpenVip = onOpenVip,
                ytDlpVersion = ytDlpVersion,
            )
        } else {
            SubPage(title = stringResource(page.titleRes), onBack = { page = SettingsPage.Index }) {
                when (page) {
                    SettingsPage.Engine -> EnginePage(settings, onChange)
                    SettingsPage.Torrent -> TorrentPage(settings, onChange)
                    SettingsPage.Files -> FilesPage(settings, onChange)
                    SettingsPage.Network -> NetworkPage(settings, onChange)
                    SettingsPage.Browser -> BrowserPage(settings, onChange)
                    SettingsPage.Appearance -> AppearancePage(settings, onChange)
                    SettingsPage.AboutEngine -> AboutEnginePage(
                        state = state,
                        ytDlpVersion = ytDlpVersion,
                        ytDlpCurrent = ytDlpCurrent,
                        onUpdateYtDlp = onUpdateYtDlp,
                    )

                    SettingsPage.About -> AboutPage()
                    SettingsPage.Index -> Unit
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

enum class SettingsPage(@androidx.annotation.StringRes val titleRes: Int) {
    Index(0),
    Engine(R.string.set_engine),
    Torrent(R.string.set_torrent),
    Files(R.string.set_files_storage),
    Network(R.string.set_network_conn),
    Browser(R.string.set_browser),
    Appearance(R.string.set_appearance),
    AboutEngine(R.string.set_engine_version),
    About(R.string.set_about_support),
}

@Composable
private fun SettingsIndex(
    state: EngineState,
    onOpen: (SettingsPage) -> Unit,
    onOpenVip: () -> Unit,
    ytDlpVersion: String,
) {
    val context = LocalContext.current
    Text(
        text = stringResource(R.string.set_title),
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
    )

    SettingsGroup(stringResource(R.string.set_group_download)) {
        SettingsRow(Glyph.Bolt, stringResource(R.string.set_engine), stringResource(R.string.set_engine_sub), accent = Color(0xFF3B82F6)) {
            onOpen(SettingsPage.Engine)
        }
        RowDivider()
        SettingsRow(Glyph.Link, stringResource(R.string.set_torrent), stringResource(R.string.set_torrent_sub), accent = Color(0xFF22C55E)) {
            onOpen(SettingsPage.Torrent)
        }
        RowDivider()
        SettingsRow(Glyph.Folder, stringResource(R.string.set_files_storage), stringResource(R.string.set_files_sub), accent = Color(0xFFA78BFA)) {
            onOpen(SettingsPage.Files)
        }
        RowDivider()
        SettingsRow(Glyph.Wifi, stringResource(R.string.set_network_conn), stringResource(R.string.set_wifi_only), accent = Color(0xFF22D3EE)) {
            onOpen(SettingsPage.Network)
        }
        RowDivider()
        // Mo: «انا لم بخرج منه بيقفل فورا». Android is allowed to reclaim a background app,
        // and a download in flight has to outlive that. The exemption is the only way to ask
        // for it, so the ask is here, in plain words, instead of the app dying quietly.
        SettingsRow(
            glyph = Glyph.Bolt,
            title = stringResource(R.string.set_battery_title),
            subtitle = stringResource(R.string.set_battery_sub),
            accent = Color(0xFFFFC24B),
        ) { requestBatteryExemption(context) }
    }

    SettingsGroup(stringResource(R.string.set_group_app)) {
        SettingsRow(Glyph.Globe, stringResource(R.string.set_browser), stringResource(R.string.set_browser_sub), accent = Color(0xFF38BDF8)) {
            onOpen(SettingsPage.Browser)
        }
        RowDivider()
        SettingsRow(Glyph.Moon, stringResource(R.string.set_appearance), stringResource(R.string.set_appearance_sub), accent = Color(0xFFA78BFA)) {
            onOpen(SettingsPage.Appearance)
        }
    }

    SettingsGroup(stringResource(R.string.set_group_language)) {
        LanguageRow()
    }

    VipCard(onOpenVip)

    SettingsGroup(stringResource(R.string.set_group_about)) {
        SettingsRow(
            glyph = Glyph.Cpu,
            title = stringResource(R.string.set_engine_version),
            subtitle = engineSubtitle(state, ytDlpVersion),
        ) { onOpen(SettingsPage.AboutEngine) }
        RowDivider()
        SettingsRow(Glyph.Info, stringResource(R.string.set_about_support), stringResource(R.string.set_version_prefix, Bidi.ltr(appVersion()))) {
            onOpen(SettingsPage.About)
        }
    }
}

/**
 * Asks Android to stop reclaiming the app while a download runs.
 *
 * The system dialog is the only honest way to ask: an app cannot grant itself the exemption.
 * If the phone refuses to show it, the list of battery settings opens instead, and a sentence
 * says what to look for - a dead tap would read as another bug.
 */
private fun requestBatteryExemption(context: android.content.Context) {
    val direct = android.content.Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        android.net.Uri.parse("package:" + context.packageName),
    )
    val list = android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    val opened = runCatching { context.startActivity(direct) }.isSuccess ||
        runCatching { context.startActivity(list) }.isSuccess
    android.widget.Toast.makeText(
        context,
        Strings.get(if (opened) R.string.set_battery_hint else R.string.root_cannot_share),
        android.widget.Toast.LENGTH_LONG,
    ).show()
}

/** «aria2 1.35.0 · yt-dlp 2024.11.18», the versions kept LTR inside the Arabic line. */
private fun engineSubtitle(state: EngineState, ytDlpVersion: String): String {
    val aria = state.aria2Version?.takeIf { it.isNotBlank() } ?: "?"
    val ytdlp = ytDlpVersion.takeIf { it.isNotBlank() } ?: Strings.get(R.string.set_not_yet)
    return "aria2 " + Bidi.ltr(aria) + " · yt-dlp " + Bidi.ltr(ytdlp)
}

/**
 * Arabic or English, right here in the index: the choice applies at once, and the screen is
 * rebuilt in the new language instead of waiting for the next launch.
 */
@Composable
private fun LanguageRow() {
    val context = LocalContext.current
    val chosen = LocaleController.current(context)
    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Choice(stringResource(R.string.set_lang_phone), chosen == LocaleController.SYSTEM) {
            LocaleController.set(context, LocaleController.SYSTEM)
            LocaleController.restart(context)
        }
        Choice(stringResource(R.string.set_lang_arabic), chosen == LocaleController.ARABIC) {
            LocaleController.set(context, LocaleController.ARABIC)
            LocaleController.restart(context)
        }
        Choice(stringResource(R.string.set_lang_english), chosen == LocaleController.ENGLISH) {
            LocaleController.set(context, LocaleController.ENGLISH)
            LocaleController.restart(context)
        }
    }
}

@Composable
private fun SettingsGroup(caption: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        text = caption,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        color = DeebMute,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 11.dp, bottom = 5.dp),
    )
    GroupCard(
        modifier = Modifier.padding(horizontal = 16.dp),
        borderColor = DeebAccent.copy(alpha = 0.18f),
    ) {
        Column(content = content)
    }
}

/** One index row: icon tile, title, live subtitle, chevron. */
@Composable
private fun SettingsRow(
    glyph: Glyph,
    title: String,
    subtitle: String,
    accent: Color = DeebAccent,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accent.copy(alpha = 0.14f))
                .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            DeebIcon(glyph, accent, size = 18.dp)
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = DeebMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DeebIcon(Glyph.Chevron, Color(0xFF4E657C), size = 15.dp)
    }
}

@Composable
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 53.dp)
            .height(1.dp)
            .background(DeebLine),
    )
}

@Composable
private fun VipCard(onOpenVip: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 11.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(
                    listOf(DeebAccent.copy(alpha = 0.13f), DeebAccent.copy(alpha = 0.03f)),
                ),
            )
            .clickable(onClick = onOpenVip)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(29.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DeebAccent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            DeebIcon(Glyph.Crown, DeebAccent, size = 17.dp)
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.set_vip_title),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.set_vip_sub),
                fontSize = 11.sp,
                color = Color(0xFF8FB9B0),
            )
        }
        Text(
            text = stringResource(R.string.set_vip_cta),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = DeebAccent,
        )
        Spacer(Modifier.width(4.dp))
        DeebIcon(Glyph.Chevron, DeebAccent, size = 13.dp)
    }
}

/** The shell every sub-page shares: a back button and the page title. */
@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(DeebSurface)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            DeebIcon(Glyph.Chevron, MaterialTheme.colorScheme.onSurface, size = 18.dp)
        }
        Spacer(Modifier.width(11.dp))
        Text(
            text = title,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
    Column(content = content)
}

/**
 * How many parts one file is cut into, as a slider: slow on the left, fast on the right.
 *
 * A stepper from 1 to 64 is up to sixty-three taps for a number he wants to feel, so the track
 * is the control and the value shows live while he drags. The row is laid out left-to-right on
 * purpose: faster is on the right in both languages, as he asked.
 */
@Composable
private fun PartsSliderRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
    /** Shown under the track, so a ceiling can explain itself where the number is set. */
    hint: String? = null,
    /** One-tap stops; the track is for feeling the number, these are for setting it. */
    presets: List<Int> = emptyList(),
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = Bidi.ltr(value),
                    style = TabularNumbers,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = value.toFloat(),
                onValueChange = { onChange(it.roundToInt().coerceIn(min, max)) },
                valueRange = min.toFloat()..max.toFloat(),
                steps = (max - min - 1).coerceAtLeast(0),
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = Strings.get(R.string.set_slower),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = Strings.get(R.string.set_faster),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            // One tap to the number he actually wants: the track is for feeling the number,
            // the presets are for setting it without dragging at all.
            if (presets.isNotEmpty()) Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { preset ->
                    val on = value == preset
                    OutlinedButton(
                        onClick = { onChange(preset) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                            contentColor = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Text(Bidi.ltr(preset), style = TabularNumbers, fontSize = 13.sp)
                    }
                }
            }
            if (hint != null) Text(
                text = hint,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun EnginePage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_group_parts)) {
        // 16 is the last number that changes anything: aria2 opens no more sockets than that per
        // file. A track that ran past it would offer numbers that do nothing.
        PartsSliderRow(
            title = stringResource(R.string.set_parts),
            value = settings.connectionsPerFile.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_FILE),
            min = 1,
            max = SpeedSettings.MAX_CONNECTIONS_PER_FILE,
            onChange = { onChange(settings.copy(connectionsPerFile = it)) },
            hint = stringResource(R.string.set_parts_hint),
            presets = listOf(1, 4, 8, 16, 32, 64),
        )
        RowDivider()
        PartsSliderRow(
            title = stringResource(R.string.set_max_conn),
            value = settings.connectionsPerServer.coerceIn(1, SpeedSettings.MAX_CONNECTIONS_PER_SERVER),
            min = 1,
            max = SpeedSettings.MAX_CONNECTIONS_PER_SERVER,
            onChange = { onChange(settings.copy(connectionsPerServer = it)) },
            hint = stringResource(R.string.set_max_conn_sub),
        )
        RowDivider()
        PartsSliderRow(
            title = stringResource(R.string.set_concurrent),
            value = settings.maxConcurrent.coerceIn(1, SpeedSettings.MAX_CONCURRENT_DOWNLOADS),
            min = 1,
            max = SpeedSettings.MAX_CONCURRENT_DOWNLOADS,
            onChange = { onChange(settings.copy(maxConcurrent = it)) },
            hint = stringResource(R.string.set_concurrent_sub),
        )
    }

    // Everything a failed download used to decide for him: how many tries, how long between
    // them, how long to wait for a connection, how many peers a torrent may have, and how many
    // redirects a link may bounce through before the app refuses it.
    SettingsGroup(stringResource(R.string.set_group_retry)) {
        StepperRow(
            title = stringResource(R.string.set_max_tries),
            subtitle = stringResource(R.string.set_max_tries_sub),
            value = settings.maxTries,
            min = 0,
            max = 100,
            onChange = { onChange(settings.copy(maxTries = it)) },
            valueLabel = if (settings.maxTries == 0) {
                stringResource(R.string.set_unlimited)
            } else {
                settings.maxTries.toString() + " " + stringResource(R.string.set_tries_short)
            },
        )
        RowDivider()
        StepperRow(
            title = stringResource(R.string.set_retry_wait),
            subtitle = stringResource(R.string.set_retry_wait_sub),
            value = settings.retryWaitSeconds,
            min = 0,
            max = 120,
            onChange = { onChange(settings.copy(retryWaitSeconds = it)) },
            valueLabel = settings.retryWaitSeconds.toString() + " " + stringResource(R.string.set_seconds_short),
        )
        RowDivider()
        StepperRow(
            title = stringResource(R.string.set_connect_timeout),
            subtitle = stringResource(R.string.set_connect_timeout_sub),
            value = settings.connectTimeoutSeconds,
            min = 5,
            max = 120,
            step = 5,
            onChange = { onChange(settings.copy(connectTimeoutSeconds = it)) },
            valueLabel = settings.connectTimeoutSeconds.toString() + " " + stringResource(R.string.set_seconds_short),
        )
        RowDivider()
        PartsSliderRow(
            title = stringResource(R.string.set_torrent_peers),
            value = settings.torrentMaxPeers.coerceIn(1, SpeedSettings.MAX_TORRENT_PEERS),
            min = 1,
            max = SpeedSettings.MAX_TORRENT_PEERS,
            onChange = { onChange(settings.copy(torrentMaxPeers = it)) },
            hint = stringResource(R.string.set_torrent_peers_sub),
            presets = listOf(20, 40, 55, 80, 100),
        )
        RowDivider()
        StepperRow(
            title = stringResource(R.string.set_max_redirects),
            subtitle = stringResource(R.string.set_max_redirects_sub),
            value = settings.maxRedirects,
            min = 0,
            max = 30,
            onChange = { onChange(settings.copy(maxRedirects = it)) },
            valueLabel = settings.maxRedirects.toString() + " " + stringResource(R.string.set_redirects_short),
        )
    }
    GroupHint(stringResource(R.string.set_retry_hint))

    SettingsGroup(stringResource(R.string.set_group_speed)) {
        SwitchRow(
            title = stringResource(R.string.set_max_wifi),
            subtitle = stringResource(R.string.set_max_wifi_sub),
            checked = settings.maxWifiMode,
            onCheckedChange = { onChange(settings.copy(maxWifiMode = it)) },
        )
        RowDivider()
        SwitchRow(
            title = stringResource(R.string.set_cap),
            subtitle = if (settings.globalCapEnabled) formatKbps(settings.globalCapKbps) else stringResource(R.string.set_off),
            checked = settings.globalCapEnabled,
            onCheckedChange = { onChange(settings.copy(globalCapEnabled = it)) },
        )
        if (settings.globalCapEnabled) {
            StepperRow(
                title = stringResource(R.string.set_limit),
                value = settings.globalCapKbps.coerceAtLeast(256),
                min = 256,
                max = 20480,
                step = 256,
                onChange = { onChange(settings.copy(globalCapKbps = it)) },
                valueLabel = formatKbps(settings.globalCapKbps.coerceAtLeast(256)),
            )
        }
        RowDivider()
        SwitchRow(
            title = stringResource(R.string.set_per_download),
            subtitle = if (settings.perDownloadCapEnabled) formatKbps(settings.perDownloadCapKbps) else stringResource(R.string.set_off),
            checked = settings.perDownloadCapEnabled,
            onCheckedChange = { onChange(settings.copy(perDownloadCapEnabled = it)) },
        )
        if (settings.perDownloadCapEnabled) {
            StepperRow(
                title = stringResource(R.string.set_limit),
                value = settings.perDownloadCapKbps.coerceAtLeast(256),
                min = 256,
                max = 20480,
                step = 256,
                onChange = { onChange(settings.copy(perDownloadCapKbps = it)) },
                valueLabel = formatKbps(settings.perDownloadCapKbps.coerceAtLeast(256)),
            )
        }
    }

    NoteCard(stringResource(R.string.set_engine_note))
}

@Composable
private fun TorrentPage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_torrent)) {
        SwitchRow(
            title = "DHT",
            subtitle = stringResource(R.string.set_dht_sub),
            checked = settings.torrentDht,
            onCheckedChange = { onChange(settings.copy(torrentDht = it)) },
        )
        RowDivider()
        SwitchRow(
            title = stringResource(R.string.set_lpd),
            subtitle = stringResource(R.string.set_lpd_sub),
            checked = settings.torrentLpd,
            onCheckedChange = { onChange(settings.copy(torrentLpd = it)) },
        )
        RowDivider()
        SwitchRow(
            title = stringResource(R.string.set_seed),
            subtitle = stringResource(R.string.set_seed_sub),
            checked = settings.torrentSeed,
            onCheckedChange = { onChange(settings.copy(torrentSeed = it)) },
        )
        StepperRow(
            title = stringResource(R.string.set_seed_ratio),
            value = (settings.torrentSeedRatio * 10).toInt().coerceIn(5, 30),
            min = 5,
            max = 30,
            onChange = { onChange(settings.copy(torrentSeedRatio = it / 10f)) },
            valueLabel = String.format(java.util.Locale.US, "%.1f", settings.torrentSeedRatio) + "\u00d7",
        )
    }
    GroupHint(stringResource(R.string.set_seed_hint))
}

@Composable
private fun FilesPage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_group_place)) {
        SwitchRow(
            title = stringResource(R.string.set_save_downloads),
            subtitle = FileSaver.DISPLAY_PATH + stringResource(R.string.set_save_downloads_suffix),
            checked = settings.saveToDownloadsFolder,
            onCheckedChange = { onChange(settings.copy(saveToDownloadsFolder = it)) },
        )
    }
}

@Composable
private fun NetworkPage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_group_network)) {
        SwitchRow(
            title = stringResource(R.string.set_wifi_only),
            subtitle = stringResource(R.string.set_wifi_only_sub),
            checked = settings.wifiOnly,
            onCheckedChange = { onChange(settings.copy(wifiOnly = it)) },
        )
    }
}

@Composable
private fun BrowserPage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_group_browser_load)) {
        SwitchRow(
            title = stringResource(R.string.set_browser_images),
            subtitle = stringResource(R.string.set_browser_images_sub),
            checked = settings.browserImages,
            onCheckedChange = { onChange(settings.copy(browserImages = it)) },
        )
    }
    SettingsGroup(stringResource(R.string.set_group_ads)) {
        SwitchRow(
            title = stringResource(R.string.set_adblock),
            subtitle = stringResource(R.string.set_adblock_sub),
            checked = settings.adBlockEnabled,
            onCheckedChange = { onChange(settings.copy(adBlockEnabled = it)) },
        )
    }
    if (settings.adBlockAllowedHosts.isNotEmpty()) {
        // One row per site, each with its own way out. The only undo used to be "clear every
        // exception", which meant one mistaken tap cost him all of them.
        SettingsGroup(stringResource(R.string.set_group_allowed)) {
            settings.adBlockAllowedHosts.forEachIndexed { index, host ->
                if (index > 0) RowDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 13.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = Bidi.auto(host),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            onChange(settings.copy(adBlockAllowedHosts = settings.adBlockAllowedHosts - host))
                        },
                    ) {
                        Text(stringResource(R.string.set_remove_exception), fontSize = 12.sp, color = DeebDanger)
                    }
                }
            }
        }
        TextButton(onClick = { onChange(settings.copy(adBlockAllowedHosts = emptyList())) }) {
            Text(stringResource(R.string.set_clear_exceptions), fontSize = 13.sp, color = DeebAccent)
        }
    }
    SettingsGroup(stringResource(R.string.set_group_search)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Choice("Google", settings.searchEngine == "google") { onChange(settings.copy(searchEngine = "google")) }
            Choice("Bing", settings.searchEngine == "bing") { onChange(settings.copy(searchEngine = "bing")) }
        }
    }
    GroupHint(stringResource(R.string.set_search_hint))
}

@Composable
private fun AppearancePage(settings: SpeedSettings, onChange: (SpeedSettings) -> Unit) {
    SettingsGroup(stringResource(R.string.set_group_theme)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Choice(stringResource(R.string.set_dark), settings.themeMode == "dark") { onChange(settings.copy(themeMode = "dark")) }
            // Withdrawn until the palette has a real light set: the row colours are fixed for
            // the dark card, so a light screen drew dark text on a navy card at 1.07:1.
            Choice(stringResource(R.string.set_system), settings.themeMode == "system") { onChange(settings.copy(themeMode = "system")) }
        }
    }
}

@Composable
private fun AboutEnginePage(
    state: EngineState,
    ytDlpVersion: String,
    ytDlpCurrent: Boolean,
    onUpdateYtDlp: () -> Unit,
) {
    var confirmUpdate by remember { mutableStateOf(false) }

    SettingsGroup(stringResource(R.string.set_group_engine)) {
        Row(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        state.engineError != null -> stringResource(R.string.set_engine_stopped)
                        state.running -> stringResource(R.string.set_engine_running)
                        else -> stringResource(R.string.set_engine_starting)
                    },
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "aria2 " + Bidi.ltr(state.aria2Version ?: "?"),
                    style = TabularNumbers,
                    fontSize = 10.sp,
                    color = DeebMuted,
                )
            }
        }
        state.engineError?.let { GroupHint(it) }
    }

    SettingsGroup("yt-dlp") {
        Row(modifier = Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("yt-dlp", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = ytDlpVersion.ifBlank { stringResource(R.string.set_not_yet) },
                    style = TabularNumbers,
                    fontSize = 10.sp,
                    color = DeebMuted,
                )
            }
            TextButton(onClick = { confirmUpdate = true }, modifier = Modifier.height(44.dp)) {
                Text(if (ytDlpCurrent) stringResource(R.string.set_up_to_date) else stringResource(R.string.set_update), fontSize = 13.sp, color = DeebAccent)
            }
        }
    }

    if (confirmUpdate) {
        AlertDialog(
            onDismissRequest = { confirmUpdate = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.set_update_title)) },
            text = {
                Text(
                    stringResource(R.string.set_update_body),
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmUpdate = false; onUpdateYtDlp() }) { Text(stringResource(R.string.set_update_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUpdate = false }) { Text(stringResource(R.string.set_cancel)) }
            },
        )
    }
}

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WolfLogo(size = 44.dp)
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.set_app_name_prefix, Bidi.ltr(appVersion())),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(3.dp))
        Text(text = stringResource(R.string.set_credit), fontSize = 11.sp, color = DeebMuted)
    }
    // A support row that goes somewhere real: it hands him the engine log in a share sheet he
    // can send to whoever he wants. There is no support address in the project, and inventing
    // one would be a dead row that looks alive.
    SettingsGroup(stringResource(R.string.set_group_support)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { shareEngineLogForSupport(context) }
                .padding(horizontal = 13.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.set_send_log),
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.set_send_log_sub),
                    fontSize = 11.sp,
                    color = DeebMuted,
                )
            }
        }
    }
}

/** Sends the engine's own log through the share sheet; nothing leaves the phone by itself. */
private fun shareEngineLogForSupport(context: android.content.Context) {
    val log = java.io.File(context.cacheDir, "aria2.log")
    if (!log.exists() || log.length() == 0L) {
        android.widget.Toast.makeText(
            context,
            Strings.get(R.string.root_no_engine_log),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val copy = java.io.File(context.cacheDir, "eldeeb-engine-log.txt")
    val shared = runCatching {
        // The names and the links are taken out here too: aria2 writes this file itself, in
        // its own process, and the lines it adds carry the file it saved and the address
        // it came from. Redact is applied where our own lines are written as well.
        copy.writeText(com.mohamedsaad.eldeeb.Redact.text(log.readText().takeLast(400_000)))
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            copy,
        )
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, Strings.get(R.string.root_engine_log))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            android.content.Intent.createChooser(send, Strings.get(R.string.root_send_engine_log))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        // The banner on the list has done its job: the trace has been sent.
        com.mohamedsaad.eldeeb.Crash.clear(context)
    }
    if (shared.isFailure) {
        android.widget.Toast.makeText(
            context,
            Strings.get(R.string.root_cannot_share),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

@Composable
private fun GroupHint(text: String) {
    Text(
        text = text,
        fontSize = 10.5.sp,
        lineHeight = 18.sp,
        color = DeebMute,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 7.dp),
    )
}

@Composable
private fun NoteCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DeebInset)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Text(text = text, fontSize = 11.sp, lineHeight = 20.sp, color = DeebMuted)
    }
}

/** aria2 puts no ceiling on --split; 32 is where other download managers stop. */
private const val MAX_PARTS = 64

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
}

/** A number set with a minus and a plus: no slider with sixty invisible tick marks. */
@Composable
private fun StepperRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
    subtitle: String? = null,
    step: Int = 1,
    valueLabel: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(text = subtitle, fontSize = 10.sp, color = DeebMuted)
            }
        }
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(DeebInset)
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepButton(plus = true, enabled = value < max) { onChange((value + step).coerceAtMost(max)) }
            // One width for every stepper in the app, and the value never wraps: a two-word
            // unit used to break onto a second line and make that row taller than its
            // neighbours, so the minus and plus stretched with it.
            Box(
                modifier = Modifier.width(74.dp).height(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = valueLabel ?: Bidi.ltr(value),
                    style = TabularNumbers,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            StepButton(plus = false, enabled = value > min) { onChange((value - step).coerceAtLeast(min)) }
        }
    }
}

@Composable
private fun StepButton(plus: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 31.dp, height = 30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (plus) "+" else "\u2212",
            fontSize = 16.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) DeebMuted else DeebMute.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(text = subtitle, fontSize = 10.sp, color = DeebMuted)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = DeebAccent,
                checkedTrackColor = DeebAccent.copy(alpha = 0.30f),
                uncheckedThumbColor = Color(0xFF7E93A6),
                uncheckedTrackColor = Color(0xFF22303E),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun Choice(title: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) DeebAccent.copy(alpha = 0.12f) else DeebInset)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) DeebAccent else DeebMuted,
        )
    }
}
