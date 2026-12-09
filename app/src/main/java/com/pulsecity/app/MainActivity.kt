package com.pulsecity.app

import android.Manifest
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withStarted
import com.pulsecity.app.city.PulseWallpaperService
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.MAX_RADAR_QUERY_LENGTH
import com.pulsecity.app.data.MIN_RADAR_QUERY_LENGTH
import com.pulsecity.app.data.RadarCatalog
import com.pulsecity.app.data.WeatherStore
import com.pulsecity.app.data.solanaAddress
import com.pulsecity.app.ui.*
import com.pulsecity.app.widget.PulseWidgetProvider
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.job

private data class MemoReview(val chain: String, val token: String? = null)

class MainActivity : ComponentActivity() {
    private var deepLink by mutableStateOf<Pair<String, String?>?>(null)
    private var openRadar by mutableStateOf(false)
    private val weatherStore by lazy { WeatherStore.get(applicationContext) }
    private val weatherPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) updateWeatherArea()
        else Toast.makeText(this, "Location permission was denied. You can choose a city instead.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLink = tokenFrom(intent)
        openRadar = intent.action == PulseWidgetProvider.ACTION_OPEN_RADAR
        val transparent = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(transparent), SystemBarStyle.dark(transparent))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Mint, onPrimary = Ink, background = Ink, onBackground = Cloud,
                surface = Panel, onSurface = Cloud, onSurfaceVariant = Muted, outline = Stroke,
                error = Coral,
            ), typography = PulseTypography) {
                val model: MainViewModel = viewModel()
                val store = model.store
                val snapshot by store.snapshot.collectAsState()
                val settings by store.settings.collectAsState()
                val district by store.district.collectAsState()
                val districtBuildings by store.districtBuildings.collectAsState()
                val refresh by store.refreshStatus.collectAsState()
                val radarCatalog by store.radar.collectAsState()
                val wallet by model.wallet.collectAsState()
                val conditions by weatherStore.state.collectAsState()
                var tab by rememberSaveable { mutableStateOf(PulseTab.City.name) }
                var token by rememberSaveable { mutableStateOf<String?>(null) }
                var pool by rememberSaveable { mutableStateOf<String?>(null) }
                var memoReview by remember { mutableStateOf<MemoReview?>(null) }
                var radarQuery by rememberSaveable { mutableStateOf("") }
                var radarSearchAttempt by remember { mutableStateOf(0) }
                val searchTerm = radarQuery.trim()
                var radarSearch by remember(searchTerm, radarSearchAttempt) {
                    mutableStateOf(RadarCatalog(loading = searchTerm.length >= MIN_RADAR_QUERY_LENGTH))
                }
                val currentTab = PulseTab.valueOf(tab)
                val tabs = rememberSaveableStateHolder()

                LaunchedEffect(store) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { store.refreshWhileVisible() }
                }
                LaunchedEffect(settings.localWeatherEnabled) {
                    if (settings.localWeatherEnabled) {
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { weatherStore.refreshWhileVisible() }
                    }
                }
                LaunchedEffect(deepLink) {
                    deepLink?.let { (address, poolAddress) ->
                        token = address
                        pool = poolAddress
                        deepLink = null
                    }
                }
                LaunchedEffect(openRadar) {
                    if (openRadar) {
                        token = null
                        pool = null
                        tab = PulseTab.Radar.name
                        openRadar = false
                    }
                }
                LaunchedEffect(currentTab, district.tokens) {
                    if (currentTab == PulseTab.District) store.districtDetails()
                }
                LaunchedEffect(currentTab) {
                    if (currentTab == PulseTab.Radar) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (true) {
                            store.refreshRadar()
                            delay(180_000L)
                        }
                    }
                }
                LaunchedEffect(currentTab, searchTerm, radarSearchAttempt) {
                    if (currentTab == PulseTab.Radar && searchTerm.length >= MIN_RADAR_QUERY_LENGTH && !radarSearch.ready) {
                        delay(350L)
                        radarSearch = store.searchRadar(searchTerm)
                    }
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
                            val selectedPool = pool
                            val matches: (CityBuilding) -> Boolean = {
                                it.token == activeToken && (selectedPool == null || it.pool == selectedPool)
                            }
                            val searchEntry = radarSearch.pools.firstOrNull(matches)
                            val catalogEntry = radarCatalog.pools.firstOrNull(matches)
                            val initial = snapshot?.buildings?.firstOrNull(matches) ?: districtBuildings.firstOrNull(matches)
                                ?: searchEntry ?: catalogEntry
                            val observedAt = when {
                                initial === searchEntry && searchEntry != null -> radarSearch.updatedAt
                                initial === catalogEntry && catalogEntry != null -> radarCatalog.updatedAt
                                else -> snapshot?.updatedAt
                            }
                            TokenScreen(
                                address = activeToken,
                                initial = initial,
                                watched = activeToken in district.tokens,
                                wallet = wallet,
                                marketSource = snapshot?.marketSource,
                                snapshotTime = observedAt,
                                onBack = { token = null; pool = null },
                                load = { store.token(activeToken, selectedPool, initial, observedAt) },
                                onWatch = {
                                    if (activeToken !in district.tokens && district.tokens.size >= com.pulsecity.app.data.CityStore.MAX_DISTRICT_TOKENS) {
                                        Toast.makeText(this@MainActivity, "My District has 12 tokens. Remove one to add another.", Toast.LENGTH_LONG).show()
                                    } else store.toggleWatch(activeToken)
                                },
                                onShare = { brief -> PoolShare.open(this@MainActivity, brief) },
                                onWallet = {
                                    if (wallet.address == null) model.connect(this@MainActivity)
                                    else memoReview = MemoReview(settings.chain, activeToken)
                                },
                            )
                        } else tabs.SaveableStateProvider(currentTab.name) { when (currentTab) {
                            PulseTab.City -> CityScreen(
                                snapshot, refresh, district, districtBuildings, settings,
                                conditions.weather.takeIf { settings.localWeatherEnabled },
                                conditions.zoneId.takeIf { settings.localWeatherEnabled },
                                onWallpaper = { tab = PulseTab.Wallpapers.name },
                                onRadar = { tab = PulseTab.Radar.name },
                                onWidget = ::pinWidget,
                                onToken = { address, poolAddress -> token = address; pool = poolAddress },
                                onRefresh = { store.requestRefresh(force = true) },
                            )
                            PulseTab.Radar -> RadarScreen(
                                snapshot, refresh,
                                catalog = radarCatalog,
                                search = radarSearch,
                                query = radarQuery,
                                onQuery = { radarQuery = it.take(MAX_RADAR_QUERY_LENGTH) },
                                onCatalogRetry = { searching ->
                                    if (searching) radarSearchAttempt++
                                    else lifecycleScope.launch { store.refreshRadar(force = true) }
                                },
                                onToken = { address, poolAddress -> token = address; pool = poolAddress },
                                onRefresh = {
                                    store.requestRefresh(force = true)
                                    lifecycleScope.launch { store.refreshRadar(force = true) }
                                    if (searchTerm.length >= MIN_RADAR_QUERY_LENGTH) radarSearchAttempt++
                                },
                            )
                            PulseTab.Wallpapers -> WallpaperStudio(
                                snapshot, district, districtBuildings, settings, conditions,
                                onStyle = { store.updateSettings(theme = it) },
                                onUseWallpaper = ::openWallpaper,
                                onToken = { address, poolAddress -> token = address; pool = poolAddress },
                                onToggleWeather = store::setLocalWeather,
                                onSelectPlace = { place -> lifecycleScope.launch { weatherStore.selectPlace(place) } },
                                onUseLocation = ::useWeatherLocation,
                                onRemoveArea = weatherStore::clearLocation,
                                searchCities = weatherStore::searchCities,
                                onLink = ::openLink,
                            )
                            PulseTab.District -> DistrictScreen(
                                district, districtBuildings, wallet, snapshot?.marketSource,
                                onToken = { token = it; pool = null },
                                onRemove = { store.toggleWatch(it) },
                                onSign = {
                                    if (wallet.address == null) model.connect(this@MainActivity)
                                    else model.signDistrict(this@MainActivity)
                                },
                                onExplore = { tab = PulseTab.Radar.name },
                            )
                            PulseTab.Wallet -> WalletScreen(
                                wallet, settings,
                                onConnect = { model.connect(this@MainActivity) },
                                onDisconnect = { model.disconnect() },
                                onMemo = { memoReview = MemoReview(settings.chain) },
                                onDistrict = { tab = PulseTab.District.name },
                                onExplorer = ::openLink,
                            )
                            PulseTab.Settings -> SettingsScreen(
                                settings, wallet,
                                onWallpapers = { tab = PulseTab.Wallpapers.name },
                                onInterval = { store.updateSettings(refreshMinutes = it) },
                                onReduceMotion = store::setReduceMotion,
                                onChain = { store.updateSettings(chain = it) },
                                onCheckSeeker = { model.checkSeeker() },
                                onLink = ::openLink,
                            )
                        } }
                    }
                }
                memoReview?.let { review ->
                    AlertDialog(
                        onDismissRequest = { memoReview = null },
                        title = { Text("Review ${chainName(review.chain)} memo") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(MemoTransaction.text(review.token), color = Cloud)
                                Text("The memo and your wallet address will be public. A network fee applies. Your wallet shows the final request before approval.")
                            }
                        },
                        dismissButton = { TextButton(onClick = { memoReview = null }) { Text("Cancel") } },
                        confirmButton = {
                            TextButton(onClick = {
                                memoReview = null
                                model.sendMemo(this@MainActivity, review.chain, review.token)
                            }) { Text("Check fee and open wallet") }
                        },
                    )
                }
                SeekerConnectDialogs(model.dialogs)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PulseWallpaperService.cityIsForeground.value = true
    }

    override fun onStop() {
        PulseWallpaperService.cityIsForeground.value = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLink = tokenFrom(intent)
        openRadar = intent.action == PulseWidgetProvider.ACTION_OPEN_RADAR
    }

    private fun tokenFrom(intent: Intent): Pair<String, String?>? {
        val uri = intent.data?.takeIf { it.isHierarchical && it.scheme == "pulsecity" && it.host == "token" }
            ?: return null
        val token = uri.pathSegments.singleOrNull()?.takeIf(solanaAddress::matches) ?: return null
        return token to uri.getQueryParameter("pool")?.takeIf(solanaAddress::matches)
    }

    private fun useWeatherLocation() {
        if (weatherStore.hasLocationPermission()) updateWeatherArea()
        else weatherPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun updateWeatherArea() {
        lifecycleScope.launch {
            lifecycle.withStarted { }
            val lookup = coroutineContext.job
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) lookup.cancel()
            }
            lifecycle.addObserver(observer)
            try {
                if (!weatherStore.useDeviceLocation()) {
                    Toast.makeText(this@MainActivity, "Approximate location unavailable. Choose a city instead.", Toast.LENGTH_LONG).show()
                }
            } finally {
                lifecycle.removeObserver(observer)
            }
        }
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

    private fun pinWidget() {
        if (!PulseWidgetProvider.requestPin(this)) {
            Toast.makeText(this, "Touch and hold your home screen. In Widgets, choose Pulse City Radar.", Toast.LENGTH_LONG).show()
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
