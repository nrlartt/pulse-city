package com.pulsecity.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as PathStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.PoolBrief
import com.pulsecity.app.city.ConstructionStage
import com.pulsecity.app.poolUrl
import com.pulsecity.app.data.Candle
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.TokenDetail
import kotlinx.coroutines.CancellationException
import kotlin.math.abs
import kotlin.math.max

@Composable
internal fun TokenScreen(
    address: String,
    initial: CityBuilding?,
    watched: Boolean,
    wallet: WalletUiState,
    snapshotTime: String?,
    onBack: () -> Unit,
    load: suspend () -> TokenDetail,
    onWatch: () -> Unit,
    onShare: (PoolBrief) -> Unit,
    onWallet: () -> Unit,
) {
    var detail by remember(address, initial?.pool) { mutableStateOf<TokenDetail?>(null) }
    var error by remember(address, initial?.pool) { mutableStateOf<String?>(null) }
    var attempt by remember(address, initial?.pool) { mutableIntStateOf(0) }
    LaunchedEffect(address, initial?.pool, attempt) {
        error = null
        try {
            detail = load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = "Live token details are temporarily unavailable."
        }
    }
    val building = detail?.token ?: initial
    val links = LocalUriHandler.current
    val provider = building?.marketSource?.takeUnless { it == MarketSource.Mixed }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton(onBack, contentPadding = PaddingValues(end = 12.dp)) {
                Text("‹  Back", color = Cloud, fontWeight = FontWeight.SemiBold)
            }
            Label("SOLANA POOL")
        }
        if (building == null) {
            ScreenTitle(shortAddress(address))
            if (error == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Loading pool details…", color = Muted, fontSize = 13.sp)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) {
                Box(Modifier.size(52.dp).background(Panel, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Text(building.symbol.take(2).uppercase(), color = Cloud, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.weight(1f)) { ScreenTitle(building.symbol, building.name) }
                if (building.isNew) Tag("New pool", Amber)
            }
            PoolPriceCard(building, detail, provider, snapshotTime, loading = detail == null && error == null)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (watched) SecondaryButton("✓ In My District", onWatch, Modifier.weight(1.2f))
                else PrimaryButton("Add to district", onWatch, Modifier.weight(1.2f))
                SecondaryButton("Share card", {
                    onShare(PoolBrief(building, detail?.ohlcv.orEmpty(), detail?.ohlcvSource,
                        detail?.ohlcvProvider, provider, detail?.updatedAt?.takeIf(String::isNotBlank) ?: snapshotTime))
                }, Modifier.weight(1f))
            }
            PanelCard {
                SectionTitle("Trading activity")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PoolMetric("24h volume", dollars(building.volume24h, true), Modifier.weight(1f))
                    PoolMetric("Liquidity", dollars(building.liquidityUsd, true), Modifier.weight(1f))
                }
                HorizontalDivider(color = Stroke)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PoolMetric("Buys · 1h", building.buys1h?.toString() ?: "—", Modifier.weight(1f), Mint)
                    PoolMetric("Sells · 1h", building.sells1h?.toString() ?: "—", Modifier.weight(1f), Coral)
                }
                if (building.isNew) PoolConstruction(ConstructionStage.forLiquidity(building.liquidityUsd))
                val tradeSource = building.largeBuySource
                val largeBuy = building.largeBuyUsd
                if (largeBuy != null && tradeSource != null) {
                    if (tradeSource != provider) {
                        Credit(source = provider)
                        HorizontalDivider(color = Stroke)
                    }
                    RiskLine("Recent large buy", dollars(largeBuy, true), Amber)
                    Credit(source = tradeSource)
                } else {
                    Credit(source = provider)
                }
            }
            PanelCard {
                SectionTitle("Risk signals")
                val verifiedRisk = building.takeIf { it.riskSource != null }
                val score = verifiedRisk?.gtScore
                RiskLine("GT Score", score?.let { "${it.toInt()} / 100" } ?: "Unavailable",
                    if (score != null && score < 45) Coral else Muted)
                AuthorityLine("Mint authority", verifiedRisk?.mintAuthority)
                AuthorityLine("Freeze authority", verifiedRisk?.freezeAuthority)
                Credit(source = verifiedRisk?.riskSource)
            }
            PanelCard {
                SectionTitle("On-chain details")
                CopyAddressRow("Token mint", building.token)
                CopyAddressRow("Pool address", building.pool)
                TextButton(onClick = { runCatching { links.openUri(poolUrl(building.pool)) } },
                    contentPadding = PaddingValues(0.dp)) { Text("View on GeckoTerminal ↗", color = Cloud) }
                HorizontalDivider(color = Stroke)
                SecondaryButton(if (wallet.address == null) "Connect wallet" else "Sign and send memo", onWallet,
                    Modifier.fillMaxWidth(), !wallet.busy)
                wallet.message?.let { Text(it, color = Muted, fontSize = 12.sp) }
            }
        }
        if (error != null) {
            PanelCard {
                Text(error.orEmpty(), color = Amber, fontSize = 13.sp)
                SecondaryButton("Retry", { attempt++ })
            }
        }
    }
}

@Composable
private fun CopyAddressRow(label: String, address: String) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(Ink)
            .clickable(role = Role.Button, onClickLabel = "Copy ${label.lowercase()}") {
                val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@clickable
                clipboard.setPrimaryClip(ClipData.newPlainText(label, address))
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
                }
            }.padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = Muted, fontSize = 12.sp)
            Text(shortAddress(address), color = Cloud, fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(16.dp)) {
                val unit = size.width / 16f
                val back = Path().apply {
                    moveTo(5f * unit, 2f * unit)
                    lineTo(12.5f * unit, 2f * unit)
                    quadraticTo(14f * unit, 2f * unit, 14f * unit, 3.5f * unit)
                    lineTo(14f * unit, 11f * unit)
                }
                val stroke = PathStroke(1.4.dp.toPx(), cap = StrokeCap.Round)
                drawPath(back, Mint, style = stroke)
                drawRoundRect(Mint, Offset(2f * unit, 5f * unit), Size(9f * unit, 9f * unit),
                    CornerRadius(1.5f * unit), style = stroke)
            }
            Text("Copy", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PoolPriceCard(building: CityBuilding, detail: TokenDetail?, provider: MarketSource?, snapshotTime: String?, loading: Boolean) {
    val tint = changeColor(building.priceChange24h)
    val chartProvider = detail?.ohlcvProvider?.takeUnless { it == MarketSource.Mixed }
    val candles = remember(detail?.ohlcv, chartProvider) {
        if (chartProvider == null) emptyList()
        else detail?.ohlcv.orEmpty().filter { it.close.isFinite() && it.close >= 0.0 }
            .distinctBy(Candle::timestamp).sortedBy(Candle::timestamp).takeLast(24)
    }
    var selection by remember(building.pool, candles) { mutableStateOf<Candle?>(null) }
    val close = selection ?: candles.lastOrNull()
    val observation = detail?.updatedAt?.takeIf(String::isNotBlank) ?: snapshotTime
    PanelCard {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            Column(Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Price · USD", color = Muted, fontSize = 12.sp)
                Text(dollars(building.priceUsd), color = Cloud, fontSize = 30.sp, lineHeight = 34.sp,
                    letterSpacing = (-1.1).sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("24h change", color = Muted, fontSize = 12.sp)
                Text(change(building.priceChange24h), color = tint, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold)
            }
        }
        if (candles.size >= 2 && close != null) {
            val chartLabel = if (detail?.ohlcvSource == "coin") "Coin hourly closes" else "Pool hourly closes"
            HorizontalDivider(color = Stroke)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(chartLabel, Modifier.weight(1f), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(dollars(close.close), color = Cloud, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            PriceChart(candles, close, tint, Modifier.fillMaxWidth().height(134.dp)) { selection = it }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(candleTime(candles.first()), Modifier.weight(1f), color = Muted, fontSize = 11.sp)
                if (selection != null) Text(candleTime(close), color = Cloud, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(candleTime(candles.last()), color = Muted, fontSize = 11.sp)
            }
            if (chartProvider != provider) Credit(source = chartProvider)
        } else {
            Text(if (loading) "Loading hourly closes…" else "Hourly price history unavailable",
                color = Muted, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (provider != null) Credit(Modifier.weight(1f), provider) else Spacer(Modifier.weight(1f))
            if (observation != null) {
                val time = localTime(observation)
                if (detail?.isCached == true) Tag("Cached · $time", Amber)
                else Text("As of $time", color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PriceChart(candles: List<Candle>, selected: Candle, tint: Color, modifier: Modifier, onSelect: (Candle) -> Unit) {
    val first = candles.first().timestamp
    val duration = (candles.last().timestamp - first).toDouble()
    val fractions = remember(candles) { candles.map { ((it.timestamp - first) / duration).toFloat() } }
    val select by rememberUpdatedState(onSelect)
    val chartDescription = "${candles.size} hourly closes. First ${dollars(candles.first().close)}. " +
        "Latest ${dollars(candles.last().close)}."
    Canvas(modifier.semantics { contentDescription = chartDescription }.pointerInput(candles) {
        detectTapGestures { tap ->
            val inset = 5.dp.toPx()
            val fraction = (tap.x - inset) / (size.width - inset * 2).coerceAtLeast(1f)
            val index = fractions.indices.minBy { abs(fractions[it] - fraction) }
            select(candles[index])
        }
    }) {
        val low = candles.minOf(Candle::close)
        val high = candles.maxOf(Candle::close)
        val range = max(high - low, max(high, 1e-12) * .024)
        val center = low + (high - low) / 2
        val inset = 5.dp.toPx()
        val points = candles.mapIndexed { index, candle ->
            Offset(inset + fractions[index] * (size.width - inset * 2),
                size.height * (.50f - ((candle.close - center) / range).toFloat() * .72f))
        }
        for (fraction in listOf(.15f, .5f, .85f)) {
            val y = size.height * fraction
            drawLine(Stroke, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        val outline = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            moveTo(points.first().x, size.height)
            points.forEach { lineTo(it.x, it.y) }
            lineTo(points.last().x, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(tint.copy(alpha = .24f), Color.Transparent)))
        drawPath(outline, tint, style = PathStroke(2.2.dp.toPx(), cap = StrokeCap.Round))
        val point = points[candles.indexOf(selected)]
        if (selected != candles.last()) drawLine(tint.copy(alpha = .42f), Offset(point.x, 0f), Offset(point.x, size.height))
        drawCircle(Ink, 5.dp.toPx(), point)
        drawCircle(tint, 3.dp.toPx(), point)
    }
}

private fun candleTime(candle: Candle): String = runCatching { localTime(java.time.Instant.ofEpochSecond(candle.timestamp).toString()) }
    .getOrDefault("—")

@Composable
private fun PoolMetric(label: String, value: String, modifier: Modifier = Modifier, tint: Color = Cloud) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, color = tint, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AuthorityLine(label: String, enabled: Boolean?) = when (enabled) {
    true -> RiskLine(label, "Enabled", Coral)
    false -> RiskLine(label, "Disabled", Mint)
    null -> RiskLine(label, "Unavailable", Muted)
}

@Composable
private fun RiskLine(label: String, value: String, tint: Color) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Muted, fontSize = 13.sp)
        Text(value, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
