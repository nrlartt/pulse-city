package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CitySettings
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.LocalWeatherState
import com.pulsecity.app.data.PulseDistrict
import com.pulsecity.app.data.WallpaperStyle
import com.pulsecity.app.data.WeatherLocationStatus
import com.pulsecity.app.data.WeatherPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.ZoneId
import kotlin.math.sin

@Composable
internal fun WallpaperStudio(
    snapshot: CitySnapshot?,
    district: PulseDistrict,
    districtBuildings: List<CityBuilding>,
    settings: CitySettings,
    conditions: LocalWeatherState,
    onStyle: (String) -> Unit,
    onUseWallpaper: (String) -> Unit,
    wallpaperPlacement: String?,
    onSeekerPerks: () -> Unit,
    onToken: (String, String?) -> Unit,
    onToggleWeather: (Boolean) -> Unit,
    onSelectPlace: (WeatherPlace) -> Unit,
    onUseLocation: () -> Unit,
    weatherLocationStatus: WeatherLocationStatus,
    onLocationSettings: () -> Unit,
    onRemoveArea: () -> Unit,
    searchCities: suspend (String) -> List<WeatherPlace>,
    onLink: (String) -> Unit,
) {
    var previewOnlyKey by rememberSaveable { mutableStateOf<String?>(null) }
    val activeStyle = WallpaperStyle.fromKey(settings.effectiveTheme)
    val style = previewOnlyKey?.let { WallpaperStyle.fromKey(it) } ?: activeStyle
    val canApply = style.isAvailable(settings.seekerUnlocked)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val chooseStyle: (WallpaperStyle) -> Unit = { option ->
        if (option.isAvailable(settings.seekerUnlocked)) {
            previewOnlyKey = null
            onStyle(option.key)
        } else previewOnlyKey = option.key
        scope.launch {
            if (settings.reduceMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }
    val weather = conditions.weather.takeIf { settings.localWeatherEnabled }
    val cityZone = conditions.zoneId.takeIf { settings.localWeatherEnabled }
    val watched = remember(district.tokens) { district.tokens.toSet() }
    val sceneCredit = rememberSceneCredit(snapshot, watched, districtBuildings, settings.reduceMotion)
    var pickingCity by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            ScreenTitle("Wallpaper studio")
        }
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(Panel).border(1.dp, Stroke, CardShape)) {
                Box(Modifier.fillMaxWidth().height(231.dp).background(paletteFor(style).sky)) {
                    CityView(snapshot, district, districtBuildings, style.key, weather, onToken, Modifier.fillMaxSize(),
                        settings.reduceMotion, cityZone)
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PreviewLabel(if (canApply) "Preview" else "Preview only")
                        Spacer(Modifier.weight(1f))
                        if (weather != null) {
                            val condition = weather.condition.label
                            PreviewLabel(if (conditions.isCached) "$condition · Cached" else condition)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 10.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(style.title, color = Cloud, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                    Text(style.description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
                    if (sceneCredit != null || weather != null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (sceneCredit != null) Credit(Modifier.weight(1f), source = sceneCredit)
                            if (weather != null) WeatherCredit()
                        }
                    }
                }
            }
            if (canApply) {
                PrimaryButton("Set as wallpaper", {
                    onUseWallpaper(style.key)
                    previewOnlyKey = null
                }, Modifier.fillMaxWidth().padding(top = 10.dp))
                if (wallpaperPlacement != null) {
                    Text(wallpaperPlacement, Modifier.padding(top = 7.dp), color = Muted,
                        style = MaterialTheme.typography.bodySmall)
                }
            } else {
                SecondaryButton("Check eligibility", onSeekerPerks, Modifier.fillMaxWidth().padding(top = 10.dp))
                TextButton(onClick = { previewOnlyKey = null }) { Text("Back to active style") }
            }
        }
        item {
            SectionTitle("Standard styles")
            LazyRow(Modifier.fillMaxWidth().selectableGroup().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(standardStyles, key = WallpaperStyle::key) { option ->
                    StyleCard(option, option == style, canApply = true, modifier = Modifier.width(124.dp)) {
                        chooseStyle(option)
                    }
                }
            }
        }
        item {
            SeekerCollection(style, settings.seekerUnlocked, onSeekerPerks, chooseStyle)
        }
        item {
            val clock by produceState(ZonedDateTime.now(cityZone ?: ZoneId.systemDefault()), cityZone) {
                while (true) {
                    value = ZonedDateTime.now(cityZone ?: ZoneId.systemDefault())
                    delay(60_000L - Math.floorMod(System.currentTimeMillis(), 60_000L))
                }
            }
            CityConditions(clock, conditions.areaLabel.takeIf { cityZone != null }, weather, snapshot?.sky,
                weatherCached = conditions.isCached)
        }
        item {
            PanelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        SectionTitle("Local weather")
                        Text("Match the sky to your city’s weather.", color = Muted, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                    PulseSwitch("Local weather", settings.localWeatherEnabled, onToggleWeather)
                }
                if (settings.localWeatherEnabled || conditions.hasArea) {
                    HorizontalDivider(color = Stroke)
                    Text(conditions.areaLabel ?: "Choose a city", color = Cloud, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    val current = conditions.weather
                    val status = when {
                        !settings.localWeatherEnabled -> "Weather is paused."
                        conditions.isRefreshing && current == null -> "Checking current conditions…"
                        current != null -> buildString {
                            append(current.condition.label)
                            current.temperatureC?.let { append(" · $it °C") }
                            if (conditions.isCached) append(" · Last known")
                        }
                        conditions.error != null -> conditions.error
                        else -> "Use city search or approximate location."
                    }
                    Text(status, color = Muted, fontSize = 13.sp)
                    if (conditions.error != null && current != null && settings.localWeatherEnabled) {
                        Text("Couldn’t refresh the weather.", color = Amber, fontSize = 12.sp)
                    }
                    if (settings.localWeatherEnabled) {
                        val locating = weatherLocationStatus == WeatherLocationStatus.Locating
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SecondaryButton(if (conditions.hasArea) "Change city" else "Choose city", { pickingCity = true },
                                Modifier.weight(1f))
                            TextButton(onUseLocation, enabled = !locating) { Text(if (locating) "Locating…" else "Use my area") }
                        }
                        WeatherLocationFeedback(weatherLocationStatus, onLocationSettings)
                        if (!conditions.hasArea) Text("Saves an approximate area on this device for weather refreshes.",
                            color = Muted, fontSize = 12.sp)
                    }
                    if (conditions.hasArea) TextButton(onRemoveArea) { Text("Forget saved area", color = Muted) }
                    if (current != null && settings.localWeatherEnabled) WeatherCredit()
                }
            }
        }
    }
    if (pickingCity) CitySearchDialog(
        searchCities = searchCities,
        onChoose = { pickingCity = false; onSelectPlace(it) },
        onDismiss = { pickingCity = false },
        onGeoNames = { onLink("https://www.geonames.org/") },
    )
}

@Composable
private fun WeatherLocationFeedback(status: WeatherLocationStatus, onSettings: () -> Unit) {
    val message = when (status) {
        WeatherLocationStatus.PermissionRequired -> "Allow approximate location for Pulse City in Android settings."
        WeatherLocationStatus.LocationOff -> "Turn on Location in Android settings to use your area."
        WeatherLocationStatus.Unavailable -> "Android couldn’t find your area. Try again or choose a city."
        else -> return
    }
    Text(message, color = Amber, style = MaterialTheme.typography.bodySmall)
    when (status) {
        WeatherLocationStatus.PermissionRequired -> TextButton(onSettings) { Text("App permissions") }
        WeatherLocationStatus.LocationOff -> TextButton(onSettings) { Text("Location settings") }
        else -> Unit
    }
}

@Composable
private fun PreviewLabel(text: String) {
    Text(text, Modifier.background(Color(0xDF101617), RoundedCornerShape(7.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp), color = Color(0xFFF0EFE8), fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun CitySearchDialog(
    searchCities: suspend (String) -> List<WeatherPlace>,
    onChoose: (WeatherPlace) -> Unit,
    onDismiss: () -> Unit,
    onGeoNames: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<WeatherPlace>()) }
    val search = {
        if (query.trim().length >= 2) {
            submitted = query.trim()
            attempt++
        }
    }
    LaunchedEffect(submitted, attempt) {
        val target = submitted ?: return@LaunchedEffect
        loading = true
        failed = false
        results = emptyList()
        try {
            results = searchCities(target)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a city") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(80) }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("City name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                )
                when {
                    loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    failed -> Text("City search is temporarily unavailable. Try again.", color = Amber)
                    results.isEmpty() && submitted != null -> Text("No cities found for $submitted.", color = Muted)
                }
                if (results.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 225.dp)) {
                        items(results, key = WeatherPlace::id) { place ->
                            TextButton(onClick = { onChoose(place) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(place.name, fontWeight = FontWeight.SemiBold, color = Cloud)
                                    if (place.subtitle.isNotBlank()) Text(place.subtitle, color = Muted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    TextButton(onGeoNames) { Text("Place names by GeoNames", fontSize = 11.sp) }
                }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        confirmButton = { TextButton(search, enabled = query.trim().length >= 2 && !loading) { Text("Search") } },
    )
}

private data class StylePalette(val sky: Color, val horizon: Color, val ground: Color, val glow: Color)

private val seekerStyles = WallpaperStyle.entries.filter(WallpaperStyle::requiresSeeker)
private val standardStyles = WallpaperStyle.entries.filterNot(WallpaperStyle::requiresSeeker)

@Composable
private fun SeekerCollection(
    selected: WallpaperStyle,
    unlocked: Boolean,
    onSeekerPerks: () -> Unit,
    onStyle: (WallpaperStyle) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(Panel)
            .background(Brush.verticalGradient(listOf(Lavender.copy(alpha = .08f), Color.Transparent)))
            .border(1.dp, Lavender.copy(alpha = .26f), CardShape).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SectionTitle("Seeker collection")
        if (!unlocked) {
            Text("Unlock with a Seeker Genesis Token or SKR in your connected wallet.", color = Muted,
                fontSize = 13.sp, lineHeight = 18.sp)
        }
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            seekerStyles.chunked(2).forEach { styles ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    styles.forEach { style ->
                        StyleCard(style, style == selected, style.isAvailable(unlocked), Modifier.weight(1f)) {
                            onStyle(style)
                        }
                    }
                }
            }
        }
        if (!unlocked) SecondaryButton("Check eligibility", onSeekerPerks, Modifier.fillMaxWidth())
    }
}

private fun paletteFor(style: WallpaperStyle) = when (style) {
    WallpaperStyle.Coast -> StylePalette(Color(0xFF596D76), Color(0xFFBBCCBF), Color(0xFF244A4A), Color(0xFF9CE0C9))
    WallpaperStyle.Alpine -> StylePalette(Color(0xFF547695), Color(0xFFDEE6E0), Color(0xFF345F71), Color(0xFFBFDEF3))
    WallpaperStyle.Aurora -> StylePalette(Color(0xFF070F2A), Color(0xFF163D61), Color(0xFF183449), Color(0xFF86F7C9))
    WallpaperStyle.Porcelain -> StylePalette(Color(0xFFE5F0F7), Color(0xFFFFEAD2), Color(0xFF426888), Color(0xFFFFE0A6))
    WallpaperStyle.Eclipse -> StylePalette(Color(0xFF14111B), Color(0xFF6B382F), Color(0xFF352326), Color(0xFFFFAE76))
    WallpaperStyle.Market -> StylePalette(Color(0xFF0B2031), Color(0xFF1A4C59), Color(0xFF173745), Mint)
    WallpaperStyle.Harbor -> StylePalette(Color(0xFF46283F), Color(0xFFD08763), Color(0xFF573A42), Amber)
    WallpaperStyle.Blueprint -> StylePalette(Color(0xFF0A2547), Color(0xFF21578C), Color(0xFF112B50), Color(0xFF8FDFFF))
    WallpaperStyle.Night -> StylePalette(Color(0xFF0D1129), Color(0xFF273358), Color(0xFF17223C), Color(0xFFC0CFFF))
    WallpaperStyle.Neon -> StylePalette(Color(0xFF211131), Color(0xFF603579), Color(0xFF321F50), Color(0xFFE9ADFF))
}

@Composable
private fun StyleCard(style: WallpaperStyle, selected: Boolean, canApply: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = paletteFor(style)
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.clip(shape).background(Panel)
        .border(if (selected) 1.5.dp else 1.dp, if (selected) palette.glow else Stroke, shape)
        .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
        .semantics { if (!canApply) stateDescription = "Preview only" }) {
        Box(Modifier.fillMaxWidth().height(70.dp)) {
            StyleThumbnail(palette, style, Modifier.fillMaxSize())
            if (selected && canApply) {
                Canvas(Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).background(Ink, CircleShape)) {
                    val first = Offset(size.width * .27f, size.height * .52f)
                    val joint = Offset(size.width * .44f, size.height * .68f)
                    val last = Offset(size.width * .74f, size.height * .34f)
                    drawLine(palette.glow, first, joint, 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(palette.glow, joint, last, 1.6.dp.toPx(), StrokeCap.Round)
                }
            } else if (!canApply) {
                Canvas(Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).background(Ink, CircleShape)) {
                    val stroke = Outline(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(Cloud, 180f, 180f, false, Offset(size.width * .38f, size.height * .24f),
                        Size(size.width * .24f, size.height * .44f), style = stroke)
                    drawRoundRect(Cloud, Offset(size.width * .29f, size.height * .46f),
                        Size(size.width * .42f, size.height * .28f), CornerRadius(1.2.dp.toPx()), style = stroke)
                }
            }
        }
        Text(style.title, Modifier.padding(horizontal = 7.dp, vertical = 6.dp), color = if (selected) palette.glow else Cloud,
            fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StyleThumbnail(palette: StylePalette, style: WallpaperStyle, modifier: Modifier) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(palette.sky, palette.horizon, palette.ground)))
        when (style) {
            WallpaperStyle.Coast -> drawCoastSwatch(palette)
            WallpaperStyle.Alpine -> drawAlpineSwatch(palette)
            WallpaperStyle.Aurora -> drawAuroraSwatch(palette)
            WallpaperStyle.Porcelain -> drawPorcelainSwatch(palette)
            WallpaperStyle.Eclipse -> drawEclipseSwatch(palette)
            else -> drawClassicSwatch(palette, style)
        }
    }
}

private fun DrawScope.drawCoastSwatch(palette: StylePalette) {
    val w = size.width
    val h = size.height
    val farHeadland = Path().apply {
        moveTo(0f, h * .50f)
        cubicTo(w * .19f, h * .36f, w * .28f, h * .50f, w * .42f, h * .58f)
        lineTo(w * .61f, h * .64f)
        lineTo(0f, h * .71f)
        close()
    }
    drawPath(farHeadland, Color(0xFF6C8D82))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF80A49D), palette.ground), startY = h * .63f, endY = h),
        topLeft = Offset(0f, h * .63f), size = Size(w, h * .37f))
    val headland = Path().apply {
        moveTo(0f, h * .33f)
        cubicTo(w * .12f, h * .28f, w * .20f, h * .42f, w * .26f, h * .43f)
        lineTo(w * .38f, h * .54f)
        lineTo(w * .49f, h * .59f)
        lineTo(w * .46f, h * .67f)
        lineTo(w * .23f, h * .75f)
        lineTo(0f, h * .77f)
        close()
    }
    drawPath(headland, Color(0xFF294F43))
    for (i in 0..8) {
        val x = w * (.014f + i * .035f)
        val base = h * (.365f + i * .018f)
        val crown = h * (if (i % 3 == 0) .12f else .082f)
        val pine = Path().apply {
            moveTo(x, base - crown)
            lineTo(x + w * .024f, base)
            lineTo(x - w * .024f, base)
            close()
        }
        drawPath(pine, Color(0xFF214037))
    }
    for (i in 0..4) {
        val y = h * (.73f + i * .047f)
        val surf = Path().apply {
            moveTo(w * (.31f - i * .04f), y + h * .044f)
            quadraticTo(w * .64f, y - h * .050f, w, y)
        }
        drawPath(surf, palette.glow.copy(alpha = .55f - i * .07f), style = Outline(h * .012f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawAlpineSwatch(palette: StylePalette) {
    val w = size.width
    val h = size.height
    val lakeLine = h * .67f
    val farPeaks = Path().apply {
        moveTo(0f, h * .47f)
        lineTo(w * .15f, h * .31f)
        lineTo(w * .29f, h * .45f)
        lineTo(w * .42f, h * .20f)
        lineTo(w * .55f, h * .37f)
        lineTo(w * .69f, h * .28f)
        lineTo(w * .82f, h * .43f)
        lineTo(w, h * .33f)
        lineTo(w, lakeLine)
        lineTo(0f, lakeLine)
        close()
    }
    drawPath(farPeaks, Color(0xFF7492A6))
    val peak = Path().apply {
        moveTo(0f, h * .63f)
        lineTo(w * .12f, h * .58f)
        lineTo(w * .31f, h * .27f)
        lineTo(w * .39f, h * .40f)
        lineTo(w * .49f, h * .49f)
        lineTo(w * .61f, h * .61f)
        lineTo(w * .79f, h * .52f)
        lineTo(w * .92f, h * .56f)
        lineTo(w, h * .51f)
        lineTo(w, lakeLine)
        lineTo(0f, lakeLine)
        close()
    }
    drawPath(peak, Color(0xFF466C84))
    val snow = Path().apply {
        moveTo(w * .31f, h * .27f)
        lineTo(w * .39f, h * .40f)
        lineTo(w * .44f, h * .45f)
        lineTo(w * .35f, h * .416f)
        lineTo(w * .32f, h * .444f)
        lineTo(w * .29f, h * .389f)
        lineTo(w * .21f, h * .43f)
        close()
    }
    drawPath(snow, Color(0xFFEAF1EB))
    drawRect(Brush.verticalGradient(listOf(Color(0xFF83B4BB), palette.ground), startY = lakeLine, endY = h),
        topLeft = Offset(0f, lakeLine), size = Size(w, h - lakeLine))
    for (i in 0..4) {
        val y = h * (.72f + i * .052f)
        drawLine(palette.glow.copy(alpha = .62f - i * .08f), Offset(w * (.08f + i * .065f), y),
            Offset(w * (.91f - i * .049f), y), h * .012f, StrokeCap.Round)
    }
}

private fun DrawScope.drawAuroraSwatch(palette: StylePalette) {
    val w = size.width
    val h = size.height
    val colors = listOf(Color(0xFF57F7BE), Color(0xFF6BFDDC), Color(0xFF84E2EB), Color(0xFF8B80E9))
    for ((index, tint) in colors.withIndex()) {
        val shift = h * (.25f + index * .071f)
        val ribbon = Path().apply {
            moveTo(-w * .08f, shift + h * .18f)
            cubicTo(w * .24f, shift - h * .35f, w * .4f, shift + h * .39f, w * 1.08f, shift - h * .2f)
        }
        drawPath(ribbon, tint.copy(alpha = .18f), style = Outline(h * .11f))
        drawPath(ribbon, tint.copy(alpha = .78f), style = Outline(h * .022f))
    }
    val ridge = Path().apply {
        moveTo(0f, h * .66f)
        lineTo(w * .16f, h * .52f)
        lineTo(w * .30f, h * .68f)
        lineTo(w * .41f, h * .61f)
        lineTo(w * .59f, h * .74f)
        lineTo(w * .80f, h * .60f)
        lineTo(w, h * .73f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(ridge, palette.sky)
    for (index in 0..5) {
        val y = h * (.79f + index * .032f)
        drawLine(palette.glow.copy(alpha = .26f - index * .03f), Offset(w * .33f + index * w * .04f, y),
            Offset(w * .63f - index * w * .022f, y), h * .01f, StrokeCap.Round)
    }
}

private fun DrawScope.drawPorcelainSwatch(palette: StylePalette) {
    val w = size.width
    val h = size.height
    drawCircle(Color(0xFFE48266), h * .161f, Offset(w * .74f, h * .31f))
    val hues = listOf(Color(0xFFA1B9CF), Color(0xFF7497B7), Color(0xFF477598), palette.ground)
    for ((index, tint) in hues.withIndex()) {
        val y = h * (.47f + index * .116f)
        val wave = Path().apply {
            moveTo(0f, y)
            cubicTo(w * .21f, y - h * .19f, w * .32f, y + h * .20f, w * .51f, y)
            cubicTo(w * .69f, y - h * .18f, w * .83f, y + h * .13f, w, y - h * .02f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(wave, tint)
        drawPath(wave, Color(0xFFF5F0DF).copy(alpha = .7f), style = Outline(h * .021f))
    }
}

private fun DrawScope.drawEclipseSwatch(palette: StylePalette) {
    val w = size.width
    val h = size.height
    val center = Offset(w * .65f, h * .40f)
    val radius = h * .27f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFF29066), Color.Transparent), center, h * .48f),
        h * .48f, center)
    drawCircle(palette.sky, radius, center)
    drawCircle(palette.glow, radius, center, style = Outline(h * .018f))
    drawArc(Color(0xFFFFE6B1), 205f, 46f, false, center - Offset(radius, radius), Size(radius * 2, radius * 2),
        style = Outline(h * .030f, cap = StrokeCap.Round))
    for (index in 0..4) {
        val y = h * (.74f + index * .058f)
        val path = Path().apply {
            moveTo(0f, y)
            for (step in 1..20) {
                val x = step / 20f
                lineTo(w * x, y + sin((x + index * .083f) * 7f) * h * .047f)
            }
        }
        drawPath(path, palette.glow.copy(alpha = .49f - index * .055f), style = Outline(h * .012f))
    }
}

private fun DrawScope.drawClassicSwatch(palette: StylePalette, style: WallpaperStyle) {
    val w = size.width
    val h = size.height
    val baseline = h * .84f
    val halo = when (style) {
        WallpaperStyle.Harbor -> Color(0xFFFDD794)
        WallpaperStyle.Night -> Cloud
        else -> palette.glow
    }
    drawCircle(halo.copy(alpha = if (style == WallpaperStyle.Harbor) .84f else .28f), h * .155f, Offset(w * .76f, h * .34f))
    for (i in 0..7) {
        val x = w * ((i - 2) * .23f)
        drawLine(palette.glow.copy(alpha = .26f), Offset(w * .53f, h * .66f), Offset(x, h), 1f)
    }
    for ((index, height) in listOf(.29f, .5f, .34f, .61f, .44f, .33f, .24f).withIndex()) {
        val x = w * (.11f + index * .102f)
        val towerWidth = w * .079f
        val roof = baseline - h * height
        val depth = w * .028f
        drawRect(palette.ground, Offset(x, roof), Size(towerWidth, baseline - roof))
        drawPath(Path().apply {
            moveTo(x, roof)
            lineTo(x + depth, roof - h * .053f)
            lineTo(x + towerWidth + depth, roof - h * .053f)
            lineTo(x + towerWidth, roof)
            close()
        }, palette.glow.copy(alpha = .45f))
        drawPath(Path().apply {
            moveTo(x + towerWidth, roof)
            lineTo(x + towerWidth + depth, roof - h * .053f)
            lineTo(x + towerWidth + depth, baseline - h * .053f)
            lineTo(x + towerWidth, baseline)
            close()
        }, palette.sky.copy(alpha = .9f))
        for (floor in 1..((baseline - roof) / (h * .095f)).toInt()) {
            val y = roof + floor * h * .09f
            drawLine(palette.glow.copy(alpha = if ((index + floor) % 3 == 0) .45f else .9f),
                Offset(x + towerWidth * .21f, y), Offset(x + towerWidth * .79f, y), h * .025f)
        }
    }
}
