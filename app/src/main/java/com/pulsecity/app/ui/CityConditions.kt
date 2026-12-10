package com.pulsecity.app.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pulsecity.app.data.CitySky
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.MarketSource
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CityConditions(
    localTime: ZonedDateTime,
    areaLabel: String?,
    weather: LocalWeather?,
    sky: CitySky?,
    modifier: Modifier = Modifier,
    weatherCached: Boolean = false,
) {
    val locale = LocalConfiguration.current.locales[0]
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val clockFormatter = remember(locale, use24Hour) {
        DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
    }
    val calendarFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val utcOffset = localTime.offset.id.takeUnless { it == "Z" }.orEmpty()
    val signal = sky?.marketSignal()

    Column(
        modifier.fillMaxWidth().background(Panel, CardShape).border(1.dp, Stroke, CardShape)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            ConditionIcon(tint = Mint) { ClockMark(Mint) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(areaLabel?.takeUnless(String::isBlank) ?: "Device time", color = Cloud,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("${clockFormatter.format(localTime)} UTC$utcOffset · ${calendarFormatter.format(localTime)}",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                if (weather != null) {
                    val temperature = weather.temperatureC?.let { " · $it °C" }.orEmpty()
                    val cached = if (weatherCached) " · Last known" else ""
                    ConditionDataLine("${weather.condition.label}$temperature$cached", Cloud) {
                        WeatherCredit()
                    }
                    weather.snowDepthCm?.takeIf { it > 0 }?.let { depth ->
                        Text("Snow cover · $depth cm", color = Cloud, style = MaterialTheme.typography.bodySmall)
                    }
                    val today = weather.solarDays.firstOrNull { it.date == localTime.toLocalDate() }
                    if (today != null) {
                        val rise = clockFormatter.format(today.sunrise.atZone(localTime.zone))
                        val set = clockFormatter.format(today.sunset.atZone(localTime.zone))
                        Text("Sunrise $rise · Sunset $set", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (signal != null) {
            HorizontalDivider(color = Stroke.copy(alpha = .78f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                val tint = signal.tint
                ConditionIcon(tint) { Glyph(PulseTab.Radar, tint, Modifier.size(21.dp)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Market sentiment", color = Cloud, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold)
                    ConditionDataLine("${signal.mood} · ${signal.metric}", tint) {
                        Credit(source = MarketSource.CoinGecko)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConditionDataLine(value: String, tint: Color, credit: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth / LocalDensity.current.fontScale < 235.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(value, color = tint, style = MaterialTheme.typography.bodySmall)
                credit()
            }
        } else {
            val creditWidth = maxWidth * .53f
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f), color = tint, style = MaterialTheme.typography.bodySmall)
                Box(Modifier.widthIn(max = creditWidth)) { credit() }
            }
        }
    }
}

@Composable
private fun ConditionIcon(tint: Color, content: @Composable () -> Unit) {
    Box(Modifier.size(34.dp).background(tint.copy(alpha = .11f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun ClockMark(tint: Color) {
    Canvas(Modifier.size(19.dp)) {
        val stroke = 1.6.dp.toPx()
        val radius = size.minDimension * .38f
        drawCircle(tint, radius, center, style = DrawStroke(stroke))
        drawLine(tint, center, center - Offset(0f, radius * .56f), stroke, StrokeCap.Round)
        drawLine(tint, center, center + Offset(radius * .44f, radius * .30f), stroke, StrokeCap.Round)
    }
}

private data class MarketSignal(val mood: String, val metric: String, val tint: Color)

private fun CitySky.marketSignal(): MarketSignal? {
    val metric = when (source) {
        "fear-greed" -> fearGreed?.takeIf { it in 0..100 }?.let { "Fear & Greed $it/100" }
        "market-change" -> marketChange24h?.takeIf(Double::isFinite)?.let { "${change(it)} market cap in 24h" }
        else -> null
    } ?: return null
    return when (mood) {
        "fear" -> MarketSignal("Fear", metric, Coral)
        "greed" -> MarketSignal("Greed", metric, Mint)
        "neutral" -> MarketSignal("Neutral", metric, Muted)
        else -> null
    }
}
