package com.pulsecity.app

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pulsecity.app.city.PulseWallpaperService
import com.pulsecity.app.data.solanaAddress
import com.pulsecity.app.ui.*
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {
    private var deepLink by mutableStateOf<Pair<String, String?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLink = tokenFrom(intent)
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(transparent), SystemBarStyle.dark(transparent))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Mint, onPrimary = Ink, background = Ink, onBackground = Cloud,
                surface = Panel, onSurface = Cloud, onSurfaceVariant = Muted, outline = Stroke,
                error = Coral,
            )) {
                val model: MainViewModel = viewModel()
                val store = model.store
                val snapshot by store.snapshot.collectAsState()
                val settings by store.settings.collectAsState()
                val district by store.district.collectAsState()
                val districtBuildings by store.districtBuildings.collectAsState()
                val refresh by store.refreshStatus.collectAsState()
                val wallet by model.wallet.collectAsState()
                var tab by rememberSaveable { mutableStateOf(PulseTab.City.name) }
                var token by rememberSaveable { mutableStateOf<String?>(null) }
                var pool by rememberSaveable { mutableStateOf<String?>(null) }
                var memoPrompt by remember { mutableStateOf(false) }
                val currentTab = PulseTab.valueOf(tab)

                LaunchedEffect(store) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { store.refreshWhileVisible() }
                }
                LaunchedEffect(deepLink) {
                    deepLink?.let { (address, poolAddress) ->
                        token = address
                        pool = poolAddress
                        deepLink = null
                    }
                }
                LaunchedEffect(currentTab, district.tokens) {
                    if (currentTab == PulseTab.District) store.districtDetails()
                }

                BackHandler(token != null || currentTab != PulseTab.City) {
                    if (token != null) {
                        token = null
                        pool = null
                    } else tab = PulseTab.City.name
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Ink,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        PulseNavigation(currentTab) {
                            token = null
                            pool = null
                            tab = it.name
                        }
                    },
                ) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        PulseHeader(wallet, onWallet = { token = null; tab = PulseTab.Wallet.name })
                        val activeToken = token
                        if (activeToken != null) {
                            TokenScreen(
                                address = activeToken,
                                initial = snapshot?.buildings?.firstOrNull {
                                    it.token == activeToken && (pool == null || it.pool == pool)
                                } ?: districtBuildings.firstOrNull { it.token == activeToken },
                                watched = activeToken in district.tokens,
                                wallet = wallet,
                                onBack = { token = null; pool = null },
                                load = { store.token(activeToken, pool) },
                                onWatch = { store.toggleWatch(activeToken) },
                                onWallet = {
                                    if (wallet.address == null) model.connect(this@MainActivity) else memoPrompt = true
                                },
                            )
                        } else when (currentTab) {
                            PulseTab.City -> CityScreen(
                                snapshot, refresh, district, districtBuildings, settings, wallet,
                                onConnect = { model.connect(this@MainActivity) },
                                onWallpaper = ::openWallpaper,
                                onToken = { address, poolAddress -> token = address; pool = poolAddress },
                                onRefresh = { store.requestRefresh(force = true) },
                            )
                            PulseTab.District -> DistrictScreen(
                                district, districtBuildings, wallet,
                                onToken = { token = it; pool = null },
                                onRemove = { store.toggleWatch(it) },
                                onSign = {
                                    if (wallet.address == null) model.connect(this@MainActivity)
                                    else model.signDistrict(this@MainActivity)
                                },
                                onExplore = { tab = PulseTab.City.name },
                            )
                            PulseTab.Wallet -> WalletScreen(
                                wallet, settings,
                                onConnect = { model.connect(this@MainActivity) },
                                onDisconnect = { model.disconnect() },
                                onMemo = { memoPrompt = true },
                                onDistrict = { tab = PulseTab.District.name },
                                onExplorer = ::openLink,
                            )
                            PulseTab.Settings -> SettingsScreen(
                                settings, wallet,
                                onTheme = { store.updateSettings(theme = it) },
                                onInterval = { store.updateSettings(refreshMinutes = it) },
                                onChain = { store.updateSettings(chain = it) },
                                onCheckSeeker = { model.checkSeeker() },
                                onLink = ::openLink,
                            )
                        }
                    }
                }
                if (memoPrompt) AlertDialog(
                    onDismissRequest = { memoPrompt = false },
                    title = { Text("Send a Solana memo?") },
                    text = { Text("Your wallet will show a memo on ${chainName(settings.chain)} and the network fee before you approve.") },
                    dismissButton = { TextButton(onClick = { memoPrompt = false }) { Text("Cancel") } },
                    confirmButton = {
                        TextButton(onClick = { memoPrompt = false; model.sendMemo(this@MainActivity, token) }) {
                            Text("Open wallet")
                        }
                    },
                )
                SeekerConnectDialogs(model.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLink = tokenFrom(intent)
    }

    private fun tokenFrom(intent: Intent): Pair<String, String?>? {
        val uri = intent.data?.takeIf { it.isHierarchical && it.scheme == "pulsecity" && it.host == "token" }
            ?: return null
        val token = uri.pathSegments.singleOrNull()?.takeIf(solanaAddress::matches) ?: return null
        return token to uri.getQueryParameter("pool")?.takeIf(solanaAddress::matches)
    }

    private fun openWallpaper() {
        val component = ComponentName(this, PulseWallpaperService::class.java)
        try {
            startActivity(Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Live wallpaper preview is unavailable on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No browser is available.", Toast.LENGTH_SHORT).show()
        }
    }
}
