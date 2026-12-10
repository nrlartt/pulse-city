package com.pulsecity.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulsecity.app.data.ALPHA_MAX_NEW_POOL_AGE_HOURS
import com.pulsecity.app.data.ALPHA_MIN_HOURLY_VOLUME_MULTIPLE
import com.pulsecity.app.data.ALPHA_MIN_LIQUIDITY_USD
import com.pulsecity.app.data.ALPHA_MIN_NEW_POOL_SWAPS_1H
import com.pulsecity.app.data.ALPHA_MIN_PREVIOUS_23H_VOLUME_USD
import com.pulsecity.app.data.ALPHA_MIN_SIDE_SHARE
import com.pulsecity.app.data.ALPHA_MIN_SWAPS_1H
import com.pulsecity.app.data.ALPHA_MIN_VOLUME_1H_USD
import com.pulsecity.app.data.ALPHA_MIN_VOLUME_24H_USD
import com.pulsecity.app.data.ALPHA_MIN_VOLUME_TO_LIQUIDITY
import com.pulsecity.app.data.AlphaSignal
import com.pulsecity.app.data.AlphaSignalKind
import com.pulsecity.app.data.MAX_ALPHA_SIGNALS
import com.pulsecity.app.data.MAX_ALPHA_SIGNALS_PER_KIND
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
internal fun AlphaIntro() {
    Column(Modifier.padding(top = 6.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Market signals", Modifier.semantics { heading() }, color = Cloud,
            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Text("Recent activity and liquidity across sampled Solana pools.", color = Muted,
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun AlphaCard(signal: AlphaSignal, showMint: Boolean, onOpen: () -> Unit) {
    val pool = signal.pool
    val tint = signal.kind.tint
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(CardShape)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = .09f), Color.Transparent)), CardShape)
            .border(1.dp, tint.copy(alpha = .34f), CardShape)
            .clickable(role = Role.Button, onClickLabel = "Inspect ${pool.symbol} pool", onClick = onOpen)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(pool.symbol, color = Cloud, fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val caption = if (showMint) "Mint ${shortAddress(pool.token)}" else pool.name
                if (!caption.equals(pool.symbol, ignoreCase = true)) {
                    Text(caption, color = Muted, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            RadarArrow(tint)
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(signal.kind.label, color = tint, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall)
            Text(signal.evidence(), color = Cloud, style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider(color = tint.copy(alpha = .19f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RadarMeasure("1h swaps", NumberFormat.getIntegerInstance().format(signal.swapsLastHour), Modifier.weight(1f))
            RadarMeasure("Pool liquidity", dollars(pool.liquidityUsd, compact = true), Modifier.weight(1f))
        }
    }
}

@Composable
internal fun AlphaMethod(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("How signals are selected", Modifier.semantics { heading() }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Pools need at least ${thresholdDollars(ALPHA_MIN_LIQUIDITY_USD)} in liquidity, " +
                    "${thresholdDollars(ALPHA_MIN_VOLUME_24H_USD)} in 24h volume and $ALPHA_MIN_SWAPS_1H swaps in the last hour.")
                AlphaRule("Buy-heavy or sell-heavy", "At least ${percentage(ALPHA_MIN_SIDE_SHARE)} of hourly swaps fall on one side.")
                AlphaRule("Volume surge", "For pools at least 24h old, hourly volume reaches ${thresholdDollars(ALPHA_MIN_VOLUME_1H_USD)} and " +
                    "${multiple(ALPHA_MIN_HOURLY_VOLUME_MULTIPLE)} the hourly average over the prior 23h. " +
                    "Those 23h need at least ${thresholdDollars(ALPHA_MIN_PREVIOUS_23H_VOLUME_USD)} in volume.")
                AlphaRule("High turnover", "24h volume is at least ${multiple(ALPHA_MIN_VOLUME_TO_LIQUIDITY)} current pool liquidity.")
                AlphaRule("Active new pool", "Pool opened within ${ALPHA_MAX_NEW_POOL_AGE_HOURS.toInt()}h and recorded at least $ALPHA_MIN_NEW_POOL_SWAPS_1H hourly swaps.")
                Text("Up to $MAX_ALPHA_SIGNALS signals, with at most $MAX_ALPHA_SIGNALS_PER_KIND per type. " +
                    "Each mint appears once using its most liquid qualifying pool. Swap counts determine the order.")
            }
        },
        confirmButton = { TextButton(onClose) { Text("Close") } },
    )
}

@Composable
private fun AlphaRule(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        Text(detail)
    }
}

private val AlphaSignalKind.label: String get() = when (this) {
    AlphaSignalKind.BuyPressure -> "Buy-heavy swaps"
    AlphaSignalKind.SellPressure -> "Sell-heavy swaps"
    AlphaSignalKind.VolumeSurge -> "Volume surge"
    AlphaSignalKind.HighTurnover -> "High turnover"
    AlphaSignalKind.NewPoolActivity -> "Active new pool"
}

private val AlphaSignalKind.tint: Color get() = when (this) {
    AlphaSignalKind.BuyPressure -> Mint
    AlphaSignalKind.SellPressure -> Coral
    AlphaSignalKind.VolumeSurge -> Lavender
    AlphaSignalKind.HighTurnover -> Cloud
    AlphaSignalKind.NewPoolActivity -> Amber
}

private fun AlphaSignal.evidence(): String = when (kind) {
    AlphaSignalKind.BuyPressure -> "${percentage(buyShare)} of swaps in the last hour were buys."
    AlphaSignalKind.SellPressure -> "${percentage(1.0 - buyShare)} of swaps in the last hour were sells."
    AlphaSignalKind.VolumeSurge -> "${dollars(pool.volume1h, compact = true)} traded in 1h, " +
        "${multiple(checkNotNull(hourlyVolumeMultiple))} the prior 23h hourly average."
    AlphaSignalKind.HighTurnover -> "${dollars(pool.volume24h, compact = true)} traded in 24h, ${multiple(volumeToLiquidity)} current liquidity."
    AlphaSignalKind.NewPoolActivity -> {
        val hour = checkNotNull(pool.ageHours).toInt()
        if (hour == 0) "Opened less than an hour before this snapshot." else "Opened ${hour}h before this snapshot."
    }
}

private fun percentage(fraction: Double): String = "${(fraction * 100).roundToInt()}%"

private fun multiple(value: Double): String = NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 1
}.format(value) + "×"

private fun thresholdDollars(value: Double): String = "\$${(value / 1_000).toInt()}K"
