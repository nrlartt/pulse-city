package com.pulsecity.app.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pulsecity.app.city.BuildingActivity
import com.pulsecity.app.city.BuildingSignal
import com.pulsecity.app.city.BuildingSignalKind
import com.pulsecity.app.city.CityPreviewView
import com.pulsecity.app.city.CityScene
import com.pulsecity.app.city.SceneInput
import com.pulsecity.app.city.accent
import com.pulsecity.app.city.marketSignal
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CityRefreshStatus
import com.pulsecity.app.data.CitySettings
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.PulseDistrict
import com.pulsecity.app.data.WallpaperStyle
import java.time.ZoneId

@Composable
internal fun CityScreen(
    snapshot: CitySnapshot?,
    refresh: CityRefreshStatus,
    district: PulseDistrict,
    districtBuildings: List<CityBuilding>,
    settings: CitySettings,
    weather: LocalWeather?,
    zoneId: ZoneId?,
    onWallpaper: () -> Unit,
    onRadar: () -> Unit,
    onWidget: () -> Unit,
    onToken: (String, String?) -> Unit,
    onRefresh: () -> Unit,
) {
    val buildings = snapshot?.buildings.orEmpty()
    val watched = remember(district.tokens) { district.tokens.toSet() }
    val signals = remember(snapshot, refresh.isCached, refresh.error, watched) {
        val watchedPools = buildings.filter { it.token in watched }.mapTo(HashSet(), CityBuilding::pool)
        BuildingActivity.select(snapshot, limit = 3, priorityPools = watchedPools)
    }
    val rising = buildings.count { (it.priceChange24h ?: 0.0) > 0.0 }
    val falling = buildings.count { (it.priceChange24h ?: 0.0) < 0.0 }
    val sceneName = WallpaperStyle.fromKey(settings.effectiveTheme).title
    val sceneCredit = rememberSceneCredit(snapshot, watched, districtBuildings, settings.reduceMotion)
    val activityCredit = remember(signals) { MarketSource.combine(signals.map(BuildingSignal::source)) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 26.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Label("SOLANA MAINNET")
                FeedStatus(snapshot, refresh)
            }
            Text("City skyline", color = Cloud, fontSize = 38.sp, lineHeight = 42.sp,
                letterSpacing = (-1.8).sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(12.dp))
        }
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(Panel).border(1.dp, Stroke, CardShape)) {
                Box(Modifier.fillMaxWidth().height(248.dp).background(Color(0xFF0B141B))) {
                    CityView(snapshot, district, districtBuildings, settings.effectiveTheme, weather,
                        onToken, Modifier.fillMaxSize(), settings.reduceMotion, zoneId)
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 13.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(sceneName, color = Cloud, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(when {
                            buildings.isEmpty() -> "Waiting for market data"
                            weather != null -> "${weather.condition.label} · Tap a tower"
                            else -> "Tap a tower to inspect a pool"
                        }, color = Muted, fontSize = 11.sp)
                    }
                    TextButton(onWallpaper, contentPadding = PaddingValues(horizontal = 12.dp)) {
                        Text("Styles ↗", fontWeight = FontWeight.Bold, color = Cloud)
                    }
                }
                if (sceneCredit != null || weather != null) {
                    HorizontalDivider(color = Stroke)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (sceneCredit != null) Credit(Modifier.weight(1f), source = sceneCredit)
                        if (weather != null) WeatherCredit()
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        if (rising + falling > 0) item {
            MarketBreadth(rising, falling)
            Spacer(Modifier.height(12.dp))
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("City activity")
                    Text("Signals from the latest market snapshot", color = Muted, fontSize = 12.sp)
                }
                TextButton(onRadar) { Text("Open Radar →", fontWeight = FontWeight.Bold) }
            }
            if (signals.isEmpty()) {
                val message = when {
                    snapshot == null && refresh.error == null -> "Activity will appear as market data arrives."
                    refresh.error != null -> "Market data couldn't refresh."
                    else -> "No recent pool signals in this snapshot."
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(message, Modifier.weight(1f), color = Muted, fontSize = 13.sp)
                    TextButton(onRefresh, enabled = !refresh.isRefreshing) { Text("Refresh") }
                }
            }
        }
        itemsIndexed(signals, key = { _, signal -> signal.pool }) { index, signal ->
            ActivityRow(signal, signal.token in watched) { onToken(signal.token, signal.pool) }
            if (index < signals.lastIndex) HorizontalDivider(color = Stroke)
        }
        if (snapshot != null && signals.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (activityCredit != null) Credit(Modifier.weight(1f), source = activityCredit)
                else Spacer(Modifier.weight(1f))
                TextButton(onRefresh, enabled = !refresh.isRefreshing) { Text(if (refresh.isRefreshing) "Refreshing" else "Refresh") }
            }
        }
        item {
            Spacer(Modifier.height(7.dp))
            CitySceneGuide()
        }
        if (snapshot != null) item {
            Spacer(Modifier.height(10.dp))
            PanelCard {
                SectionTitle("Market overview")
                val sky = snapshot.sky
                val sentiment = if (sky.marketSignal() == null) null else when (sky.source) {
                    "fear-greed" -> "${sky.fearGreed} / 100"
                    else -> sky.marketChange24h?.let(::change)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("POOLS", buildings.size.toString(), Modifier.weight(.9f))
                    Stat("NEW POOLS", buildings.count(CityBuilding::isNew).toString(), Modifier.weight(1.05f))
                    if (sentiment != null) {
                        Stat(if (sky.source == "fear-greed") "FEAR & GREED" else "MARKET · 24H", sentiment,
                            Modifier.weight(1.25f))
                    }
                }
                val overviewCredit = MarketSource.combine(buildings.map { it.marketSource ?: snapshot.marketSource } +
                    MarketSource.CoinGecko.takeIf { sentiment != null })
                Credit(source = overviewCredit)
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(CardShape).border(1.dp, Stroke, CardShape).clickable(onClick = onWidget)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(PulseTab.Radar, Muted, Modifier.size(21.dp))
                Text("Add Radar widget", Modifier.weight(1f), color = Cloud, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("+", color = Mint, fontSize = 21.sp)
            }
        }
    }
}

@Composable
internal fun rememberSceneCredit(
    snapshot: CitySnapshot?, watched: Set<String>, districtBuildings: List<CityBuilding>, reduceMotion: Boolean,
): MarketSource? {
    val staticScene = reduceMotion || !ValueAnimator.areAnimatorsEnabled()
    return remember(snapshot, watched, districtBuildings, staticScene) {
        CityScene.credit(SceneInput(snapshot, watched, districtBuildings, reduceMotion = staticScene))
    }
}

@Composable
private fun FeedStatus(snapshot: CitySnapshot?, refresh: CityRefreshStatus) {
    val live = snapshot != null && !refresh.isCached && refresh.error == null
    val label = when {
        refresh.isRefreshing && snapshot == null -> "Syncing"
        snapshot == null -> "Awaiting data"
        !live -> "Cached ${localTime(snapshot.updatedAt)}"
        else -> "Live ${localTime(snapshot.updatedAt)}"
    }
    val tint = if (live) Mint else if (refresh.error != null) Amber else Muted
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Text(label, color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MarketBreadth(rising: Int, falling: Int) {
    val total = rising + falling
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("↑ $rising rising", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Label("24H BREADTH")
            Text("↓ $falling falling", color = Coral, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(3.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            if (rising > 0) Box(Modifier.weight(rising.toFloat() / total).fillMaxHeight().background(Mint))
            if (falling > 0) Box(Modifier.weight(falling.toFloat() / total).fillMaxHeight().background(Coral))
        }
    }
}

@Composable
private fun ActivityRow(signal: BuildingSignal, watched: Boolean, onOpen: () -> Unit) {
    val color = Color(0xff000000.toInt() or signal.kind.accent())
    val (title, mark) = when (signal.kind) {
        BuildingSignalKind.LargeBuy -> "Large buy" to "↗"
        BuildingSignalKind.Active -> "Busy pool" to "≈"
        BuildingSignalKind.NewPool -> "New listing" to "+"
        BuildingSignalKind.Gain -> "Price gain" to "↑"
        BuildingSignalKind.Loss -> "Price drop" to "↓"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 56.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconTint = if (watched) Lavender else color
        Box(Modifier.size(34.dp).background(iconTint.copy(alpha = .12f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center) {
            if (watched) Glyph(PulseTab.District, iconTint, Modifier.size(18.dp))
            else Text(mark, color = iconTint, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        Column(Modifier.weight(1f)) {
            Text(signal.symbol, color = Cloud, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (watched) "$title · In My District" else title, color = Muted, fontSize = 12.sp)
        }
        Text(signal.label, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text("›", color = Muted, fontSize = 20.sp)
    }
}

@Composable
internal fun CityView(
    snapshot: CitySnapshot?,
    district: PulseDistrict,
    districtBuildings: List<CityBuilding>,
    theme: String,
    weather: LocalWeather?,
    onToken: (String, String?) -> Unit,
    modifier: Modifier,
    reduceMotion: Boolean = false,
    zoneId: ZoneId? = null,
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
                preview.setAnimationActive(visible)
            }
        }
        val observer = LifecycleEventObserver { _, _ -> update() }
        lifecycle.addObserver(observer)
        update()
        onDispose {
            lifecycle.removeObserver(observer)
            preview.setAnimationActive(false)
        }
    }
    AndroidView(
        factory = { preview }, modifier = modifier,
        update = { view ->
            view.onTokenSelected = { token, pool -> selectToken.value(token, pool) }
            view.submit(snapshot, watched, theme, districtBuildings, weather, reduceMotion, zoneId)
        },
    )
}

@Composable
internal fun Stat(label: String, value: String, modifier: Modifier = Modifier, color: Color = Cloud) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(label)
        Text(value, color = color, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}
