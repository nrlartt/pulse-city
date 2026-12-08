package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as PathStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.data.CityBuilding
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal val Ink = Color(0xFF0A1220)
internal val Panel = Color(0xFF121F30)
internal val Stroke = Color(0xFF293B50)
internal val Cloud = Color(0xFFEAF1FA)
internal val Muted = Color(0xFFA7BBCE)
internal val Mint = Color(0xFF61EAC9)
internal val Coral = Color(0xFFFF907F)
internal val Amber = Color(0xFFF5C67D)
internal val Lavender = Color(0xFFB3A6FF)
internal val CardShape = RoundedCornerShape(22.dp)

internal enum class PulseTab { City, District, Wallet, Settings }

@Composable
internal fun PulseHeader(wallet: WalletUiState, onWallet: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(Mint, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
            Glyph(PulseTab.City, Ink, Modifier.size(23.dp))
        }
        Text("Pulse City", Modifier.padding(start = 11.dp).weight(1f), color = Cloud,
            fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.9).sp)
        Credential(wallet.address?.let(::shortAddress) ?: "Wallet", onWallet, wallet.address != null)
    }
}

@Composable
internal fun PulseNavigation(selected: PulseTab, onSelect: (PulseTab) -> Unit) {
    Column(Modifier.background(Ink).navigationBarsPadding()) {
        HorizontalDivider(color = Stroke)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            PulseTab.entries.forEach { tab ->
                val color = if (tab == selected) Mint else Muted
                Column(
                    Modifier.weight(1f).height(57.dp).clickable(role = Role.Tab) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(45.dp, 29.dp).background(
                            if (tab == selected) Mint.copy(alpha = 0.14f) else Color.Transparent,
                            RoundedCornerShape(11.dp),
                        ),
                        contentAlignment = Alignment.Center,
                    ) { Glyph(tab, color, Modifier.size(19.dp)) }
                    Text(tab.name, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Glyph(tab: PulseTab, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val step = size.width / 24f
        val line = 1.7f * step
        fun segment(x: Float, y: Float, endX: Float, endY: Float) = drawLine(
            color, Offset(x * step, y * step), Offset(endX * step, endY * step), line, StrokeCap.Round,
        )
        when (tab) {
            PulseTab.City -> {
                segment(2f, 20f, 22f, 20f)
                segment(5f, 19f, 5f, 10f); segment(5f, 10f, 9f, 10f)
                segment(9f, 19f, 9f, 4f); segment(9f, 4f, 15f, 4f)
                segment(15f, 4f, 15f, 19f); segment(15f, 11f, 20f, 11f)
                segment(20f, 11f, 20f, 19f)
                segment(12f, 8f, 12f, 9f); segment(12f, 13f, 12f, 14f)
            }
            PulseTab.District -> {
                val path = Path().apply {
                    moveTo(12f * step, 3f * step)
                    lineTo(21f * step, 8f * step)
                    lineTo(21f * step, 16f * step)
                    lineTo(12f * step, 21f * step)
                    lineTo(3f * step, 16f * step)
                    lineTo(3f * step, 8f * step)
                    close()
                }
                drawPath(path, color, style = PathStroke(line))
                segment(3f, 8f, 12f, 13f); segment(21f, 8f, 12f, 13f); segment(12f, 13f, 12f, 21f)
            }
            PulseTab.Wallet -> {
                segment(3f, 6f, 19f, 6f); segment(3f, 6f, 3f, 19f)
                segment(3f, 19f, 21f, 19f); segment(21f, 19f, 21f, 8f)
                segment(3f, 8f, 21f, 8f); segment(14f, 14f, 21f, 14f)
                drawCircle(color, step, Offset(15f * step, 14f * step))
            }
            PulseTab.Settings -> {
                listOf(6f to 8f, 12f to 15f, 18f to 10f).forEach { (y, x) ->
                    segment(3f, y, 21f, y)
                    drawCircle(color, 2.4f * step, Offset(x * step, y * step))
                }
            }
        }
    }
}

@Composable
internal fun Credential(text: String, onClick: () -> Unit, active: Boolean) {
    Row(
        Modifier.border(1.dp, Stroke, RoundedCornerShape(13.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(if (active) Mint else Muted, RoundedCornerShape(6.dp)))
        Text(text, color = if (active) Mint else Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Tag(text: String, color: Color = Mint) {
    Text(text, Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp), color = color,
        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, fontSize = 10.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Label(text: String, color: Color = Muted) {
    Text(text, color = color, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
        fontWeight = FontWeight.Medium, letterSpacing = 1.1.sp)
}

@Composable
internal fun ScreenTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Cloud, fontSize = 36.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-1.6).sp)
        subtitle?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = Cloud, fontSize = 21.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun Credit(modifier: Modifier = Modifier) {
    Text("Data by CoinGecko", modifier, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
internal fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(13.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(13.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Panel, CardShape).border(1.dp, Stroke, CardShape)
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
internal fun PoolRow(building: CityBuilding, onClick: () -> Unit) {
    val tint = changeColor(building.priceChange24h)
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(37.dp).background(tint.copy(alpha = 0.13f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center) {
            Text(building.symbol.take(2).uppercase(Locale.ROOT), color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(building.symbol, color = Cloud, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(building.name, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (building.isNew) Tag("NEW", Amber)
        Text(change(building.priceChange24h), color = tint, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
    }
}

internal fun chainName(chain: String) = if (chain == "solana:mainnet") "Mainnet" else "Devnet"
internal fun shortAddress(address: String) = "${address.take(4)}…${address.takeLast(4)}"
internal fun changeColor(value: Double?) = when {
    value == null || value == 0.0 -> Muted
    value > 0 -> Mint
    else -> Coral
}
internal fun change(value: Double?): String = value?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "—"
internal fun dollars(value: Double?, compact: Boolean = false): String {
    if (value == null) return "—"
    val units = abs(value)
    val formatted = when {
        compact && units >= 1_000_000_000 -> String.format(Locale.US, "%.2fB", value / 1_000_000_000)
        compact && units >= 1_000_000 -> String.format(Locale.US, "%.2fM", value / 1_000_000)
        compact && units >= 1_000 -> String.format(Locale.US, "%.2fK", value / 1_000)
        units >= 1 || units == 0.0 -> String.format(Locale.US, "%,.2f", value)
        units >= 0.000001 -> String.format(Locale.US, "%.6f", value).trimEnd('0')
        else -> String.format(Locale.US, "%.3g", value)
    }
    return "$$formatted"
}
internal fun localTime(iso: String): String = runCatching {
    DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(iso))
}.getOrDefault("—")
