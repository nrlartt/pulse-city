package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as PathStroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.R
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.WEATHER_SOURCE_URL
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal val Ink = Color(0xFF101212)
internal val Panel = Color(0xFF191D1F)
internal val Stroke = Color(0xFF30383A)
internal val Cloud = Color(0xFFF0EFE8)
internal val Muted = Color(0xFFA9B1AD)
internal val Mint = Color(0xFF74F0C4)
internal val Coral = Color(0xFFFF9A8A)
internal val Amber = Color(0xFFF0C17C)
internal val Lavender = Color(0xFFC4B8F6)
internal val CardShape = RoundedCornerShape(16.dp)

private val Manrope = FontFamily(listOf(400, 500, 600, 700, 800).map { weight ->
    Font(R.font.manrope, weight = FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
})

internal val PulseTypography = Typography().run {
    copy(
        bodyLarge = bodyLarge.copy(fontFamily = Manrope),
        bodyMedium = bodyMedium.copy(fontFamily = Manrope),
        bodySmall = bodySmall.copy(fontFamily = Manrope),
        titleLarge = titleLarge.copy(fontFamily = Manrope, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontFamily = Manrope),
        labelLarge = labelLarge.copy(fontFamily = Manrope),
    )
}

internal enum class PulseTab(val label: String) {
    City("City"), Radar("Radar"), District("District"), Wallpapers("Styles"), Settings("Settings"), Wallet("Wallet")
}

private val navigationTabs = PulseTab.entries.filter { it != PulseTab.Wallet }

@Composable
internal fun PulseHeader(wallet: WalletUiState, onWallet: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val iconShape = RoundedCornerShape(9.dp)
        Box(Modifier.size(32.dp).background(Panel, iconShape).border(1.dp, Stroke, iconShape),
            contentAlignment = Alignment.Center) {
            Glyph(PulseTab.City, Mint, Modifier.size(20.dp))
        }
        Text("Pulse City", Modifier.padding(start = 9.dp, end = 8.dp).weight(1f), color = Cloud,
            fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.65).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Credential(wallet.address?.let(::shortAddress) ?: "Wallet", onWallet, wallet.address != null)
    }
}

@Composable
internal fun PulseNavigation(selected: PulseTab, onSelect: (PulseTab) -> Unit) {
    Column(Modifier.background(Panel).navigationBarsPadding()) {
        HorizontalDivider(color = Stroke)
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 8.dp, vertical = 2.dp)) {
            navigationTabs.forEach { tab ->
                val active = tab == selected
                Column(
                    Modifier.weight(1f).heightIn(min = 51.dp).selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                        .padding(vertical = 3.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        Modifier.size(38.dp, 24.dp).background(
                            if (active) Mint.copy(alpha = .12f) else Color.Transparent,
                            RoundedCornerShape(8.dp),
                        ),
                        contentAlignment = Alignment.Center,
                    ) { Glyph(tab, if (active) Mint else Muted, Modifier.size(18.dp)) }
                    Text(tab.label, color = if (active) Cloud else Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun Glyph(tab: PulseTab, color: Color, modifier: Modifier) {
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
            PulseTab.Radar -> {
                val center = Offset(12f * step, 12f * step)
                drawCircle(color, 8.5f * step, center, style = PathStroke(line))
                drawCircle(color.copy(alpha = .65f), 4.6f * step, center, style = PathStroke(line * .8f))
                segment(12f, 12f, 18.3f, 5.7f)
                drawCircle(color, 1.7f * step, Offset(8.7f * step, 15.5f * step))
            }
            PulseTab.Wallpapers -> {
                val path = Path().apply {
                    moveTo(4f * step, 4f * step)
                    lineTo(20f * step, 4f * step)
                    lineTo(20f * step, 20f * step)
                    lineTo(4f * step, 20f * step)
                    close()
                }
                drawPath(path, color, style = PathStroke(line))
                drawCircle(color, 1.4f * step, Offset(15.5f * step, 8.5f * step))
                segment(4f, 17f, 9f, 11f); segment(9f, 11f, 15f, 17f); segment(15f, 17f, 20f, 12f)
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
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(start = 2.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.background(Panel, shape).border(1.dp, Stroke, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (active) Box(Modifier.size(6.dp).background(Mint, RoundedCornerShape(6.dp)))
            else Glyph(PulseTab.Wallet, Muted, Modifier.size(15.dp))
            Text(text, color = Cloud, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Tag(text: String, color: Color = Mint) {
    Text(text, Modifier.background(color.copy(alpha = 0.11f), RoundedCornerShape(6.dp))
        .padding(horizontal = 7.dp, vertical = 3.dp), color = color,
        fontWeight = FontWeight.SemiBold, fontSize = 11.sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Label(text: String, color: Color = Muted, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = color, fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold, letterSpacing = .8.sp)
}

@Composable
internal fun ScreenTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, Modifier.semantics { heading() }, color = Cloud, fontSize = 34.sp, lineHeight = 38.sp,
            fontWeight = FontWeight.Bold, letterSpacing = (-1.35).sp)
        subtitle?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, color = Cloud, fontSize = 20.sp, letterSpacing = (-0.42).sp,
        fontWeight = FontWeight.Bold)
}

@Composable
internal fun Credit(modifier: Modifier = Modifier, source: MarketSource?) {
    if (source == null) return
    val links = LocalUriHandler.current
    val openLink = LinkInteractionListener { link ->
        if (link is LinkAnnotation.Url) runCatching { links.openUri(link.url) }
    }
    val credit = buildAnnotatedString {
        if (source == MarketSource.Mixed) {
            append("Powered by ")
            withLink(LinkAnnotation.Url(MarketSource.CoinGecko.url, linkInteractionListener = openLink)) { append("CoinGecko API") }
            append(" · ")
            withLink(LinkAnnotation.Url(MarketSource.GeckoTerminal.url, linkInteractionListener = openLink)) { append("GeckoTerminal") }
        } else {
            withLink(LinkAnnotation.Url(source.url, linkInteractionListener = openLink)) { append(source.credit) }
        }
    }
    Text(credit, modifier, color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
internal fun WeatherCredit(modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Text("Open-Meteo ↗", modifier.clickable { runCatching { links.openUri(WEATHER_SOURCE_URL) } },
        color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
}

@Composable
internal fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(11.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(11.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Cloud), border = BorderStroke(1.dp, Stroke)) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun PulseSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedThumbColor = Ink,
            checkedTrackColor = Mint,
            checkedBorderColor = Mint,
            uncheckedThumbColor = Cloud,
            uncheckedTrackColor = Color(0xFF323A3C),
            uncheckedBorderColor = Color(0xFF87938F),
        ),
        thumbContent = {
            Canvas(Modifier.size(12.dp)) {
                val stroke = 1.5.dp.toPx()
                val mark = if (checked) Mint else Ink
                if (checked) {
                    val joint = Offset(size.width * .42f, size.height * .69f)
                    drawLine(mark, Offset(size.width * .19f, size.height * .47f), joint, stroke, StrokeCap.Round)
                    drawLine(mark, joint, Offset(size.width * .81f, size.height * .30f), stroke, StrokeCap.Round)
                } else {
                    drawLine(mark, Offset(size.width * .24f, center.y), Offset(size.width * .76f, center.y), stroke, StrokeCap.Round)
                }
            }
        },
    )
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
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(36.dp).background(Ink, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center) {
            Text(building.symbol.take(2).uppercase(Locale.ROOT), color = Cloud, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(building.symbol, color = Cloud, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(building.name, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (building.isNew) Tag("New", Amber)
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
