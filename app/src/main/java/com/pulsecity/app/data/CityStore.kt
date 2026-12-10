package com.pulsecity.app.data

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.pulsecity.app.BuildConfig
import com.pulsecity.app.widget.PulseWidgetProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class CityStore private constructor(private val context: Context) {
    private val baseUrl = BuildConfig.PULSE_PROXY_URL.trim().trimEnd('/')
    private val preferences = context.getSharedPreferences("pulse-city", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cityCache = AtomicFile(File(context.filesDir, "city-snapshot.json"))
    private val districtCache = AtomicFile(File(context.filesDir, "district-snapshot.json"))
    private val radarCache = AtomicFile(File(context.filesDir, "radar-catalog.json"))
    private val refreshMutex = Mutex()
    private val districtMutex = Mutex()
    private val radarMutex = Mutex()
    private var cacheLoaded = false
    private var radarCacheLoaded = false
    private var radarLastAttempt = -ATTEMPT_SPACING_MILLIS
    private var radarRetryAfter = 0L
    private var lastAttempt = -ATTEMPT_SPACING_MILLIS
    private var retryAfter = 0L
    private var districtLastAttempt = 0L
    private var districtLastTokens = emptyList<String>()
    private var seekerCheck = 0L

    private val mutableSnapshot = MutableStateFlow<CitySnapshot?>(null)
    val snapshot = mutableSnapshot.asStateFlow()
    private val mutableRefreshStatus = MutableStateFlow(CityRefreshStatus())
    val refreshStatus = mutableRefreshStatus.asStateFlow()
    private val mutableRadar = MutableStateFlow(RadarCatalog())
    internal val radar = mutableRadar.asStateFlow()
    private val mutableSettings = MutableStateFlow(readSettings())
    val settings = mutableSettings.asStateFlow()
    private val mutableDistrict = MutableStateFlow(readDistrict())
    val district = mutableDistrict.asStateFlow()
    private val mutableDistrictBuildings = MutableStateFlow<List<CityBuilding>>(emptyList())
    val districtBuildings = mutableDistrictBuildings.asStateFlow()

    init {
        scope.launch { refreshMutex.withLock { loadCache() } }
        scheduleRefresh(updateExisting = false)
    }

    suspend fun refresh(force: Boolean = false): CitySnapshot? {
        refreshFromNetwork(force)
        if (district.value.tokens.isNotEmpty()) scope.launch { districtDetails() }
        return snapshot.value
    }

    internal suspend fun cachedSnapshot(): CitySnapshot? = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            loadCache()
            snapshot.value
        }
    }

    fun requestRefresh(force: Boolean = true) = scope.launch { refresh(force) }

    internal suspend fun refreshRadar(force: Boolean = false) = withContext(Dispatchers.IO) {
        radarMutex.withLock {
            if (!radarCacheLoaded) {
                radarCacheLoaded = true
                runCatching { JSONObject(radarCache.readFully().toString(Charsets.UTF_8)).toRadarCatalog(cached = true) }
                    .getOrNull()?.let { mutableRadar.value = it }
            }
            val now = SystemClock.elapsedRealtime()
            val spacing = if (force) FORCED_ATTEMPT_SPACING_MILLIS else ATTEMPT_SPACING_MILLIS
            if (now < radarRetryAfter || now - radarLastAttempt < spacing) return@withLock
            radarLastAttempt = now
            mutableRadar.value = radar.value.copy(loading = true, error = false)
            try {
                val response = requestJson(endpoint("/pools"))
                val catalog = response.body.toRadarCatalog(response.isStale)
                cache(radarCache, response.content)
                mutableRadar.value = catalog
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (failure is HttpStatusException && failure.status == 429) {
                    radarRetryAfter = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(failure.retryAfterSeconds ?: 60)
                }
                mutableRadar.value = radar.value.copy(error = true, cached = radar.value.ready)
            } finally {
                mutableRadar.value = radar.value.copy(loading = false)
            }
        }
    }

    internal suspend fun searchRadar(query: String): RadarCatalog = withContext(Dispatchers.IO) {
        val term = query.trim()
        require(term.length in MIN_RADAR_QUERY_LENGTH..MAX_RADAR_QUERY_LENGTH)
        val encoded = URLEncoder.encode(term, Charsets.UTF_8.name())
        try {
            val response = requestJson(endpoint("/pools?query=$encoded"))
            response.body.toRadarCatalog(response.isStale)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RadarCatalog(error = true)
        }
    }

    /** Run in the owner's visible lifecycle. Cancellation stops scheduled foreground updates. */
    suspend fun refreshWhileVisible() {
        settings.map { it.refreshMinutes }.distinctUntilChanged().collectLatest { minutes ->
            while (currentCoroutineContext().isActive) {
                refresh()
                delay(TimeUnit.MINUTES.toMillis(minutes.toLong()))
            }
        }
    }

    private fun scheduleRefresh(updateExisting: Boolean) {
        val minutes = settings.value.refreshMinutes.coerceAtLeast(15).toLong()
        val request = PeriodicWorkRequestBuilder<CityRefreshWorker>(minutes, TimeUnit.MINUTES)
            .setInitialDelay(minutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "pulse-city-refresh",
            if (updateExisting) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    internal suspend fun refreshFromNetwork(force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            loadCache()
            val now = SystemClock.elapsedRealtime()
            val minimumInterval = if (force) FORCED_ATTEMPT_SPACING_MILLIS else ATTEMPT_SPACING_MILLIS
            if (now < retryAfter || now - lastAttempt < minimumInterval) {
                return@withLock snapshot.value != null && refreshStatus.value.error == null
            }
            lastAttempt = now
            mutableRefreshStatus.value = refreshStatus.value.copy(isRefreshing = true)
            try {
                val response = requestJson(endpoint("/city"))
                val current = response.body.toCitySnapshot()
                cache(cityCache, response.content)
                mutableSnapshot.value = current
                mutableRefreshStatus.value = CityRefreshStatus(isCached = response.isStale)
                PulseWidgetProvider.publish(context, current)
                true
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                val wait = (failure as? HttpStatusException)?.retryAfterSeconds
                    ?: if (failure is HttpStatusException && failure.status == 429) 60 else null
                if (wait != null) retryAfter = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(wait)
                mutableRefreshStatus.value = CityRefreshStatus(
                    isCached = snapshot.value != null,
                    error = failure.displayMessage(),
                )
                false
            } finally {
                mutableRefreshStatus.value = refreshStatus.value.copy(isRefreshing = false)
            }
        }
    }

    suspend fun token(
        address: String, pool: String? = null, fallback: CityBuilding? = null, fallbackUpdatedAt: String? = null,
    ): TokenDetail = withContext(Dispatchers.IO) {
        require(solanaAddress.matches(address)) { "Invalid Solana token address" }
        require(pool == null || solanaAddress.matches(pool)) { "Invalid Solana pool address" }
        val query = pool?.let { "?pool=$it" }.orEmpty()
        try {
            val response = requestJson(endpoint("/token/$address$query"))
            val detail = response.body.toTokenDetail()
            if (detail.token.token != address || (pool != null && detail.token.pool != pool)) {
                throw IOException("The data server returned a different pool.")
            }
            detail.copy(isCached = response.isStale)
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            refreshMutex.withLock { loadCache() }
            val city = snapshot.value
            fun matches(candidate: CityBuilding): Boolean = candidate.token == address && (pool == null || candidate.pool == pool)
            if (fallback != null && matches(fallback)) {
                return@withContext TokenDetail(fallbackUpdatedAt.orEmpty(), fallback, emptyList(), isCached = true)
            }
            val cached = (districtBuildings.value + city?.buildings.orEmpty()).firstOrNull(::matches)
            if (cached != null) return@withContext TokenDetail(city?.updatedAt.orEmpty(), cached, emptyList(), isCached = true)
            val catalog = radar.value
            val catalogPool = catalog.pools.firstOrNull(::matches) ?: throw IOException(failure.displayMessage(), failure)
            TokenDetail(catalog.updatedAt.orEmpty(), catalogPool, emptyList(), isCached = true)
        }
    }

    suspend fun districtDetails(): List<CityBuilding> = withContext(Dispatchers.IO) {
        refreshMutex.withLock { loadCache() }
        districtMutex.withLock {
            val tokens = district.value.tokens
            if (tokens.isEmpty()) return@withLock emptyList()
            val now = SystemClock.elapsedRealtime()
            if (tokens == districtLastTokens && now - districtLastAttempt < ATTEMPT_SPACING_MILLIS) {
                return@withLock districtBuildings.value
            }
            districtLastTokens = tokens
            districtLastAttempt = now
            try {
                val response = requestJson(endpoint("/district?tokens=${tokens.joinToString(",")}"))
                val buildings = response.body.getJSONArray("buildings").toBuildings(MAX_DISTRICT_TOKENS)
                cache(districtCache, response.content)
                synchronized(preferences) {
                    if (tokens == district.value.tokens) updateDistrictBuildings(buildings)
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                synchronized(preferences) { updateDistrictBuildings(districtBuildings.value) }
            }
            districtBuildings.value
        }
    }

    fun toggleWatch(address: String): Boolean {
        if (!solanaAddress.matches(address)) return false
        val watching = synchronized(preferences) {
            val tokens = district.value.tokens
            val updated = if (address in tokens) tokens - address else {
                if (tokens.size >= MAX_DISTRICT_TOKENS) return false
                tokens + address
            }
            saveDistrict(PulseDistrict(tokens = updated))
            updateDistrictBuildings(districtBuildings.value)
            address in updated
        }
        scope.launch { districtDetails() }
        return watching
    }

    /** Sign the exact message before saving it. Any edit to the watchlist invalidates that signature. */
    fun districtMessage(walletAddress: String): String = buildString {
        appendLine("I own this district")
        appendLine("Pulse City • ${settings.value.chain}")
        appendLine("Wallet $walletAddress")
        append("Tokens ${district.value.tokens.sorted().joinToString(", ")}")
    }

    fun saveDistrictSignature(walletAddress: String, message: String, signature: String): Boolean =
        synchronized(preferences) {
            if (!solanaAddress.matches(walletAddress) || message != districtMessage(walletAddress) || signature.isBlank()) {
                return@synchronized false
            }
            saveDistrict(district.value.copy(signedBy = walletAddress, signature = signature))
            true
        }

    fun updateSettings(
        theme: String = settings.value.theme,
        refreshMinutes: Int = settings.value.refreshMinutes,
        chain: String = settings.value.chain,
    ) {
        val changedInterval = synchronized(preferences) {
            val previous = settings.value
            val nextChain = chain.takeIf { it == "solana:devnet" || it == "solana:mainnet" } ?: previous.chain
            val chainChanged = nextChain != previous.chain
            val seekerUnlocked = previous.seekerUnlocked && !chainChanged
            val style = WallpaperStyle.fromKey(theme)
            val next = previous.copy(
                theme = theme.takeIf { style.key == it && style.isAvailable(seekerUnlocked) } ?: previous.theme,
                refreshMinutes = refreshMinutes.takeIf { it in REFRESH_INTERVALS } ?: previous.refreshMinutes,
                chain = nextChain,
                seekerUnlocked = seekerUnlocked,
            )
            if (previous == next) return
            preferences.edit().putString("theme", next.theme).putInt("refresh", next.refreshMinutes)
                .putString("chain", next.chain).apply()
            if (chainChanged) {
                clearSeeker()
                if (district.value.signature != null) saveDistrict(district.value.copy(signedBy = null, signature = null))
            }
            mutableSettings.value = next
            previous.refreshMinutes != next.refreshMinutes
        }
        if (changedInterval) scheduleRefresh(updateExisting = true)
    }

    fun setLocalWeather(enabled: Boolean) = synchronized(preferences) {
        if (settings.value.localWeatherEnabled == enabled) return@synchronized
        preferences.edit().putBoolean("localWeather", enabled).apply()
        mutableSettings.value = settings.value.copy(localWeatherEnabled = enabled)
    }

    fun setReduceMotion(enabled: Boolean) = synchronized(preferences) {
        val current = settings.value
        if (current.reduceMotion == enabled) return@synchronized
        preferences.edit().putBoolean("reduceMotion", enabled).apply()
        mutableSettings.value = current.copy(reduceMotion = enabled)
    }

    suspend fun verifySeeker(walletAddress: String, chain: String = settings.value.chain): SeekerAccess {
        val unavailable = SeekerAccess(SeekerStatus.UNAVAILABLE, SeekerStatus.UNAVAILABLE)
        val check = synchronized(preferences) {
            if (chain != settings.value.chain) return unavailable
            if (!solanaAddress.matches(walletAddress)) {
                clearSeeker()
                return unavailable
            }
            if (preferences.getString("seekerWallet", null) != walletAddress) setSeekerProof(null)
            ++seekerCheck
        }
        val result = SeekerVerifier.verify(walletAddress)
        synchronized(preferences) {
            if (check == seekerCheck) {
                val sameWallet = preferences.getString("seekerWallet", null) == walletAddress
                val proof = result.retainingCachedProof(
                    // Older versions only persisted Genesis Token access.
                    sgtWasVerified = sameWallet && preferences.getBoolean("seekerSgt", true),
                    skrWasVerified = sameWallet && preferences.getBoolean("seekerSkr", false),
                )
                setSeekerProof(walletAddress.takeIf { proof.unlocked }, proof)
            }
        }
        return result
    }

    fun clearSeeker() = synchronized(preferences) {
        seekerCheck++
        setSeekerProof(null)
    }

    private fun endpoint(path: String): String {
        if (baseUrl.isBlank()) throw IOException("The Pulse City data server is not configured.")
        return baseUrl + path
    }

    private fun loadCache() {
        if (cacheLoaded) return
        cacheLoaded = true
        val cached = runCatching { JSONObject(cityCache.readFully().toString(Charsets.UTF_8)).toCitySnapshot() }
            .getOrNull()
        if (cached != null) {
            mutableSnapshot.value = cached
            mutableRefreshStatus.value = CityRefreshStatus(isCached = true)
        }
        val watched = runCatching {
            JSONObject(districtCache.readFully().toString(Charsets.UTF_8))
                .getJSONArray("buildings").toBuildings(MAX_DISTRICT_TOKENS)
        }.getOrDefault(emptyList())
        synchronized(preferences) { updateDistrictBuildings(watched) }
    }

    private fun cache(file: AtomicFile, bytes: ByteArray) {
        val output = try { file.startWrite() } catch (_: IOException) { return }
        try {
            output.write(bytes)
            file.finishWrite(output)
        } catch (_: IOException) {
            file.failWrite(output)
        }
    }

    private fun readSettings(): CitySettings = CitySettings(
        theme = WallpaperStyle.fromKey(preferences.getString("theme", null)).key,
        refreshMinutes = preferences.getInt("refresh", 5).takeIf { it in REFRESH_INTERVALS } ?: 5,
        chain = preferences.getString("chain", null)?.takeIf { it == "solana:mainnet" } ?: "solana:devnet",
        seekerUnlocked = preferences.getString("seekerWallet", null)?.let(solanaAddress::matches) == true,
        localWeatherEnabled = preferences.getBoolean("localWeather", false),
        reduceMotion = preferences.getBoolean("reduceMotion", false),
    )

    private fun setSeekerProof(wallet: String?, proof: SeekerAccess? = null) {
        val editor = preferences.edit()
        val cached = proof?.takeIf { wallet != null && it.unlocked }
        if (cached != null) {
            editor.putString("seekerWallet", wallet)
                .putBoolean("seekerSgt", cached.sgt == SeekerStatus.VERIFIED)
                .putBoolean("seekerSkr", cached.skr == SeekerStatus.VERIFIED)
        } else {
            editor.remove("seekerWallet").remove("seekerSgt").remove("seekerSkr")
        }
        editor.apply()
        mutableSettings.value = settings.value.copy(seekerUnlocked = cached != null)
    }

    private fun readDistrict(): PulseDistrict {
        val tokens = runCatching {
            val array = JSONArray(preferences.getString("districtTokens", "[]"))
            (0 until minOf(array.length(), MAX_DISTRICT_TOKENS))
                .mapNotNull { array.optString(it).takeIf(solanaAddress::matches) }.distinct()
        }.getOrDefault(emptyList())
        return PulseDistrict(tokens, preferences.getString("districtOwner", null), preferences.getString("districtSignature", null))
    }

    private fun saveDistrict(district: PulseDistrict) {
        preferences.edit().putString("districtTokens", JSONArray(district.tokens).toString())
            .putString("districtOwner", district.signedBy).putString("districtSignature", district.signature).apply()
        mutableDistrict.value = district
    }

    private fun updateDistrictBuildings(buildings: List<CityBuilding>) {
        val city = snapshot.value
        val cityBuildings = city?.buildings.orEmpty().map { building ->
            if (building.marketSource == null && city?.marketSource != null) {
                building.copy(marketSource = city.marketSource)
            } else building
        }
        val candidates = (buildings + cityBuildings).distinctBy(CityBuilding::token)
        mutableDistrictBuildings.value = district.value.tokens.mapNotNull { token ->
            candidates.firstOrNull { it.token == token }
        }
    }

    companion object {
        const val MAX_DISTRICT_TOKENS = 12
        val REFRESH_INTERVALS = listOf(5, 10, 15, 30)
        private const val ATTEMPT_SPACING_MILLIS = 30_000L
        private const val FORCED_ATTEMPT_SPACING_MILLIS = 3_000L

        @Volatile private var instance: CityStore? = null
        fun get(context: Context): CityStore = instance ?: synchronized(this) {
            instance ?: CityStore(context.applicationContext).also { instance = it }
        }
    }
}

private fun JSONObject.toRadarCatalog(cached: Boolean) = RadarCatalog(
    pools = getJSONArray("buildings").toBuildings(MAX_RADAR_POOLS),
    source = MarketSource.parse(optString("source")),
    ready = true,
    cached = cached,
    updatedAt = getString("updatedAt"),
)

class CityRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val store = CityStore.get(applicationContext)
        val updated = store.refreshFromNetwork()
        if (updated && store.district.value.tokens.isNotEmpty()) store.districtDetails()
        return if (!updated && runAttemptCount < 2) Result.retry() else Result.success()
    }
}

private fun Exception.displayMessage(): String = when (this) {
    is HttpStatusException -> when (status) {
        404 -> "This market data is unavailable from Pulse City."
        429 -> "Market data is temporarily rate limited."
        else -> "The market data server is temporarily unavailable."
    }
    is SocketTimeoutException -> "The market data server timed out."
    else -> message?.takeIf { it == "The Pulse City data server is not configured." }
        ?: "Could not reach the market data server."
}
