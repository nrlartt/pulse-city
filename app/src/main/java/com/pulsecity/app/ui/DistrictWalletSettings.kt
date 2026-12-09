package com.pulsecity.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.WalletUiState
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySettings
import com.pulsecity.app.data.CityStore
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.PulseDistrict
import com.pulsecity.app.data.SeekerStatus
import com.pulsecity.app.data.WallpaperStyle

@Composable
internal fun DistrictScreen(
    district: PulseDistrict,
    buildings: List<CityBuilding>,
    wallet: WalletUiState,
    marketSource: MarketSource?,
    onToken: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSign: () -> Unit,
    onExplore: () -> Unit,
) {
    ScreenColumn {
        ScreenTitle("My District", "Your watchlist has its own city block. A rooftop light marks activity.")
        PanelCard {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label("DISTRICT OWNERSHIP", Mint)
                Tag(if (district.signature == null) "UNSIGNED" else "SIGNED", if (district.signature == null) Amber else Mint)
            }
            Text(district.signedBy?.let { "Signed by ${shortAddress(it)}" } ?: "I own this district", color = Cloud,
                fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text("A wallet message signs the current watchlist. Editing the list clears its signature.", color = Muted, fontSize = 13.sp)
            PrimaryButton(if (wallet.address == null) "Connect wallet" else "Sign my district", onSign,
                Modifier.fillMaxWidth(), !wallet.busy)
            wallet.message?.let { Text(it, color = if (district.signature == null) Muted else Mint, fontSize = 13.sp) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SectionTitle("Watchlist")
            Tag("${district.tokens.size} ${if (district.tokens.size == 1) "TOKEN" else "TOKENS"}")
        }
        if (district.tokens.isEmpty()) {
            PanelCard {
                Text("Your block is empty.", color = Cloud, fontWeight = FontWeight.SemiBold)
                Text("Open a pool and add it to My District.", color = Muted, fontSize = 14.sp)
                SecondaryButton("Explore the city", onExplore)
            }
        }
        district.tokens.forEach { token ->
            val building = buildings.firstOrNull { it.token == token }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (building != null) PoolRow(building) { onToken(token) }
                    else TextButton(onClick = { onToken(token) }) { Text(shortAddress(token)) }
                }
                TextButton(onClick = { onRemove(token) }) { Text("Remove", color = Coral, fontSize = 12.sp) }
            }
        }
        if (buildings.isNotEmpty()) Credit(source = marketSource)
    }
}

@Composable
internal fun WalletScreen(
    wallet: WalletUiState,
    settings: CitySettings,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onMemo: () -> Unit,
    onDistrict: () -> Unit,
    onExplorer: (String) -> Unit,
) {
    ScreenColumn {
        ScreenTitle("Wallet", "Connect and approve requests with your Solana wallet.")
        PanelCard {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label("MOBILE WALLET ADAPTER", Mint)
                Tag(chainName(settings.chain).uppercase(), Lavender)
            }
            if (wallet.address == null) {
                SectionTitle("Connect a wallet")
                Text("Use a compatible wallet on your device. The Solana Mobile Fake Wallet works on an emulator.", color = Muted)
                PrimaryButton("Connect wallet", onConnect, Modifier.fillMaxWidth(), !wallet.busy)
            } else {
                SectionTitle("Connected")
                SelectionContainer { Text(wallet.address, color = Mint, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
                SecondaryButton("Disconnect", onDisconnect, enabled = !wallet.busy)
            }
            wallet.message?.let { Text(it, color = Muted, fontSize = 13.sp) }
        }
        PanelCard {
            SectionTitle("Sign a district message")
            Text("Sign “I own this district” with the contents of your watchlist. This message has no network fee.", color = Muted, fontSize = 14.sp)
            SecondaryButton("Open My District", onDistrict, Modifier.fillMaxWidth())
        }
        PanelCard {
            SectionTitle("Send a memo")
            Text("Publish a memo on ${chainName(settings.chain)}. A SOL network fee applies.", color = Muted, fontSize = 14.sp)
            PrimaryButton("Sign and send memo", onMemo, Modifier.fillMaxWidth(), wallet.address != null && !wallet.busy)
            wallet.transaction?.let { signature ->
                val suffix = if (wallet.transactionChain == "solana:devnet") "?cluster=devnet" else ""
                TextButton(onClick = { onExplorer("https://explorer.solana.com/tx/$signature$suffix") }) {
                    Text("View transaction in Solana Explorer")
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    settings: CitySettings,
    wallet: WalletUiState,
    onWallpapers: () -> Unit,
    onInterval: (Int) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onChain: (String) -> Unit,
    onCheckSeeker: () -> Unit,
    onLink: (String) -> Unit,
) {
    ScreenColumn {
        ScreenTitle("Settings", "Control the skyline, data refresh and wallet network.")
        PanelCard {
            SectionTitle("Wallpaper and weather")
            Text("${WallpaperStyle.fromKey(settings.effectiveTheme).title} · Local weather ${if (settings.localWeatherEnabled) "on" else "off"}",
                color = Muted, fontSize = 13.sp)
            SecondaryButton("Open Wallpaper studio", onWallpapers, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Reduce motion", color = Cloud, fontWeight = FontWeight.SemiBold)
                    Text("Still skyline with activity in the City list.", color = Muted, fontSize = 13.sp)
                }
                Switch(checked = settings.reduceMotion, onCheckedChange = onReduceMotion,
                    modifier = Modifier.semantics { contentDescription = "Reduce motion" })
            }
        }
        PanelCard {
            SectionTitle("Seeker perks")
            Text("Verified Seeker Genesis Token holders can use Neon Night.", color = Muted, fontSize = 13.sp)
            val seekerMessage = when (wallet.seekerStatus) {
                SeekerStatus.VERIFIED -> "Seeker Genesis Token verified on mainnet."
                SeekerStatus.NOT_HELD -> "This wallet holds no verified Seeker Genesis Token."
                SeekerStatus.UNAVAILABLE -> "Seeker verification is temporarily unavailable."
                null -> if (wallet.address == null) "Connect a wallet to check for a Seeker Genesis Token." else "Checking for a Seeker Genesis Token…"
            }
            Text(seekerMessage, color = Muted, fontSize = 13.sp)
            if (wallet.address != null && wallet.seekerStatus != null) TextButton(onCheckSeeker) { Text("Check again") }
        }
        PanelCard {
            SectionTitle("Data refresh")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CityStore.REFRESH_INTERVALS.forEach { minutes ->
                    Option("${minutes}m", settings.refreshMinutes == minutes, { onInterval(minutes) },
                        modifier = Modifier.weight(1f), compact = true)
                }
            }
            Text("Interval while the city is visible. Android schedules background refreshes at 15 minutes or longer.",
                color = Muted, fontSize = 13.sp)
            Credit()
            TextButton(onClick = { onLink("https://www.coingecko.com/en/api") }) { Text("CoinGecko API") }
        }
        PanelCard {
            SectionTitle("Wallet network")
            Option("Devnet", settings.chain == "solana:devnet", { onChain("solana:devnet") }, enabled = !wallet.busy)
            Option("Mainnet", settings.chain == "solana:mainnet", { onChain("solana:mainnet") }, enabled = !wallet.busy)
            Text("The wallet network controls where memos are sent. The city follows Solana mainnet pools.", color = Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 20.dp, end = 20.dp, top = 13.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp), content = content)
}

@Composable
private fun Option(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth(),
    compact: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.heightIn(min = 45.dp).background(if (isSelected) Mint.copy(alpha = 0.09f) else Ink, shape)
            .border(1.dp, if (isSelected) Mint.copy(alpha = 0.7f) else Stroke, shape)
            .semantics { selected = isSelected }.clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = if (compact) 4.dp else 12.dp, vertical = 9.dp),
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = if (isSelected) Mint else if (enabled) Cloud else Muted,
            fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        if (isSelected && !compact) Text("✓", color = Mint, fontWeight = FontWeight.Bold)
    }
}
