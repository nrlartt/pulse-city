package com.pulsecity.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.city.CityPreviewView
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CityRefreshStatus
import com.pulsecity.app.data.CitySettings
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.PulseDistrict

@Composable
internal fun CityScreen(
    snapshot: CitySnapshot?,
    refresh: CityRefreshStatus,
    district: PulseDistrict,
    districtBuildings: List<CityBuilding>,
    settings: CitySettings,
    wallet: WalletUiState,
    onConnect: () -> Unit,
    onWallpaper: () -> Unit,
    onToken: (String, String?) -> Unit,
    onRefresh: () -> Unit,
) {
    val buildings = snapshot?.buildings.orEmpty()
    val sky = snapshot?.sky
    val mood = when (sky?.mood) {
        "fear" -> "Storm"
        "greed" -> "Sunset"
        else -> "Clear"
    }
    val moodColor = when (sky?.mood) { "fear" -> Lavender; "greed" -> Amber; else -> Mint }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenTitle("The market, alive.", "Solana pools become a skyline you can set as your wallpaper.")
        }
        item {
            Box(Modifier.fillMaxWidth().height(338.dp).clip(CardShape).background(Panel).border(1.dp, Stroke, CardShape)) {
                CityView(snapshot, district, districtBuildings, settings, onToken, Modifier.fillMaxSize())
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Tag(when {
                        refresh.isRefreshing && snapshot == null -> "SYNCING"
                        snapshot == null -> "NO LIVE SNAPSHOT"
                        refresh.isCached -> "CACHED · ${localTime(snapshot.updatedAt)}"
                        else -> "LIVE · ${localTime(snapshot.updatedAt)}"
                    }, if (refresh.isCached || snapshot == null) Amber else Mint)
                    if (snapshot != null && sky?.source != "unavailable") Tag(mood.uppercase(), moodColor)
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Ink.copy(alpha = 0.91f))
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (buildings.isEmpty()) "Waiting for pool data" else "Tap a building to inspect", color = Cloud,
                        fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    Credit()
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PrimaryButton("Set as wallpaper", onWallpaper, Modifier.weight(1.2f))
                if (wallet.address == null) SecondaryButton("Connect wallet", onConnect, Modifier.weight(1f), !wallet.busy)
                else SecondaryButton("Refresh data", onRefresh, Modifier.weight(1f), !refresh.isRefreshing)
            }
            if (wallet.address == null) wallet.message?.let { Text(it, color = Muted, fontSize = 12.sp) }
        }
        if (snapshot == null && refresh.error != null) item {
            PanelCard {
                Text(refresh.error.orEmpty(), color = Amber)
                TextButton(onRefresh, enabled = !refresh.isRefreshing) { Text("Retry") }
            }
        }
        if (snapshot != null) {
            item {
                PanelCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Stat("POOLS", buildings.size.toString(), Modifier.weight(1f))
                        Stat("NEW", buildings.count(CityBuilding::isNew).toString(), Modifier.weight(1f))
                        val sentimentValue = sky?.fearGreed?.let { "$it / 100" } ?: change(sky?.marketChange24h)
                        Stat(if (sky?.fearGreed != null) "FEAR & GREED" else "MARKET · 24H", sentimentValue,
                            Modifier.weight(1.6f), moodColor)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionTitle("City pools")
                    if (wallet.address == null) TextButton(onRefresh, enabled = !refresh.isRefreshing) {
                        Text(if (refresh.isRefreshing) "Updating" else "Refresh")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tag("↑ 24H GAIN", Mint)
                    Tag("↓ 24H LOSS", Coral)
                    Tag("SCAFFOLD · NEW", Amber)
                }
            }
            items(buildings, key = CityBuilding::id) { building ->
                PoolRow(building) { onToken(building.token, building.pool) }
            }
            item { Credit() }
        }
    }
}

@Composable
private fun CityView(
    snapshot: CitySnapshot?,
    district: PulseDistrict,
    districtBuildings: List<CityBuilding>,
    settings: CitySettings,
    onToken: (String, String?) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val selectToken = rememberUpdatedState(onToken)
    val preview = remember(context) { CityPreviewView(context) }
    val watched = remember(district.tokens) { district.tokens.toSet() }
    DisposableEffect(lifecycle, preview) {
        var resumed = false
        fun update() {
            val visible = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (resumed != visible) {
                resumed = visible
                if (visible) preview.onResume() else preview.onPause()
            }
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            if (resumed) preview.onPause()
        }
    }
    AndroidView(
        factory = { preview }, modifier = modifier,
        update = { view ->
            view.onTokenSelected = { token, pool -> selectToken.value(token, pool) }
            view.submit(snapshot, watched, settings.effectiveTheme, districtBuildings)
        },
    )
}

@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Cloud) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(label)
        Text(value, color = color, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}
