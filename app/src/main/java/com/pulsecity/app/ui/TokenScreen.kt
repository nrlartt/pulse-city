package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as PathStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.data.Candle
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.TokenDetail
import kotlinx.coroutines.CancellationException
import kotlin.math.max

@Composable
internal fun TokenScreen(
    address: String,
    initial: CityBuilding?,
    watched: Boolean,
    wallet: WalletUiState,
    onBack: () -> Unit,
    load: suspend () -> TokenDetail,
    onWatch: () -> Unit,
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
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
        .padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton(onBack) { Text("‹  Back") }
            Credit()
        }
        Label("SOLANA POOL")
        if (building == null) {
            ScreenTitle(shortAddress(address))
            if (error == null) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ScreenTitle(building.symbol, building.name) }
                if (building.isNew) Tag("NEW POOL", Amber)
            }
            PanelCard {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Label("PRICE · USD")
                        Text(dollars(building.priceUsd), color = Cloud, fontSize = 32.sp,
                            letterSpacing = (-1.2).sp, fontWeight = FontWeight.Bold)
                    }
                    Tag("${change(building.priceChange24h)} · 24H", changeColor(building.priceChange24h))
                }
                val ohlcv = detail?.ohlcv.orEmpty().takeLast(24)
                if (ohlcv.size >= 2) {
                    PriceChart(ohlcv, changeColor(building.priceChange24h), Modifier.fillMaxWidth().height(114.dp))
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Label(if (detail?.ohlcvSource == "coin") "COIN OHLC · USD" else "POOL HOURLY CLOSES · USD")
                        Text("${ohlcv.size} candles", color = Muted, fontSize = 11.sp)
                    }
                } else {
                    Text(if (detail == null && error == null) "Loading hourly closes…" else "Hourly price history unavailable",
                        color = Muted, fontSize = 12.sp)
                }
                detail?.takeIf(TokenDetail::isCached)?.let { Tag("CACHED · ${localTime(it.updatedAt)}", Amber) }
            }
            PanelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Stat("VOLUME · 24H", dollars(building.volume24h, true), Modifier.weight(1f))
                    Stat("LIQUIDITY", dollars(building.liquidityUsd, true), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Stat("BUYS · 1H", building.buys1h?.toString() ?: "—", Modifier.weight(1f), Mint)
                    Stat("SELLS · 1H", building.sells1h?.toString() ?: "—", Modifier.weight(1f), Coral)
                }
                building.largeBuyUsd?.let {
                    Text("Recent large buy ${dollars(it, true)}", color = Amber, fontSize = 12.sp)
                }
            }
            PanelCard {
                SectionTitle("Risk signals")
                RiskLine("GT Score", building.gtScore?.let { "${it.toInt()} / 100" } ?: "Unavailable",
                    if ((building.gtScore ?: 100.0) < 45) Coral else Muted)
                AuthorityLine("Mint authority", building.mintAuthority)
                AuthorityLine("Freeze authority", building.freezeAuthority)
            }
            SecondaryButton(if (watched) "Remove from My District" else "Add to My District", onWatch, Modifier.fillMaxWidth())
            PrimaryButton(if (wallet.address == null) "Connect wallet" else "Sign and send memo", onWallet,
                Modifier.fillMaxWidth(), !wallet.busy)
            wallet.message?.let { Text(it, color = Muted, fontSize = 12.sp) }
            Text("Mint ${shortAddress(building.token)}  ·  Pool ${shortAddress(building.pool)}", color = Muted, fontSize = 12.sp)
        }
        if (error != null) {
            Text(error.orEmpty(), color = Amber, fontSize = 13.sp)
            TextButton(onClick = { attempt++ }) { Text("Retry") }
        }
    }
}

@Composable
private fun PriceChart(candles: List<Candle>, tint: Color, modifier: Modifier) {
    Canvas(modifier) {
        val values = candles.map(Candle::close)
        val low = values.min()
        val high = values.max()
        val range = max(high - low, max(high, 0.000000001) * 0.001)
        val chartHeight = size.height * 0.78f
        val points = values.mapIndexed { i, price ->
            Offset(i * size.width / (values.size - 1), size.height * 0.89f - ((price - low) / range).toFloat() * chartHeight)
        }
        for (fraction in listOf(0.2f, 0.5f, 0.8f)) {
            val y = size.height * fraction
            drawLine(Stroke.copy(alpha = 0.8f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        val outline = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            addPath(outline)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(tint.copy(alpha = 0.3f), tint.copy(alpha = 0.02f))))
        drawPath(outline, tint, style = PathStroke(2.dp.toPx(), cap = StrokeCap.Round))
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
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(label, color = Cloud, fontSize = 14.sp)
        Tag(value, tint)
    }
}
