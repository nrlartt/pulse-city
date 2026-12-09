package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.data.CityBuilding
import com.pulsecity.app.data.CityRefreshStatus
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.MAX_RADAR_QUERY_LENGTH
import com.pulsecity.app.data.MIN_RADAR_QUERY_LENGTH
import com.pulsecity.app.data.MarketSource
import com.pulsecity.app.data.RadarCatalog
import com.pulsecity.app.data.RadarMode
import com.pulsecity.app.data.radarPools
import com.pulsecity.app.data.swapsLastHour
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun RadarScreen(
    snapshot: CitySnapshot?,
    refresh: CityRefreshStatus,
    catalog: RadarCatalog,
    search: RadarCatalog,
    query: String,
    onQuery: (String) -> Unit,
    onCatalogRetry: (searching: Boolean) -> Unit,
    onToken: (String, String) -> Unit,
    onRefresh: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(RadarMode.Movers) }
    val term = query.trim()
    val isQuery = mode == RadarMode.All && term.isNotEmpty()
    val liveSearch = isQuery && term.length >= MIN_RADAR_QUERY_LENGTH
    val buildings = remember(snapshot, catalog.pools, catalog.source) {
        (withSource(snapshot?.buildings.orEmpty(), snapshot?.marketSource) + withSource(catalog.pools, catalog.source))
            .distinctBy(CityBuilding::pool)
    }
    val pools = remember(buildings, mode, term, liveSearch, search.pools, search.source) {
        val local = radarPools(buildings, mode, term)
        if (liveSearch) {
            val byPool = buildings.associateBy(CityBuilding::pool)
            val remote = withSource(search.pools, search.source).map { result ->
                byPool[result.pool]?.takeIf { it.token == result.token } ?: result
            }
            (remote + local)
                .distinctBy(CityBuilding::pool)
                .sortedBy {
                    when {
                        it.pool == term || it.token == term -> 0
                        it.symbol.equals(term, ignoreCase = true) -> 1
                        else -> 2
                    }
                }
        } else local
    }
    val duplicateSymbols = remember(pools) {
        pools.groupingBy { it.symbol.uppercase(Locale.ROOT) }.eachCount().filterValues { it > 1 }.keys
    }
    val provider = remember(pools) {
        val providers = pools.mapNotNull(CityBuilding::marketSource).distinct()
        if (providers.size > 1) MarketSource.Mixed else providers.singleOrNull()
    }
    val leader = pools.firstOrNull().takeUnless { mode == RadarMode.All }
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    val selectMode = { next: RadarMode ->
        if (next != mode) {
            focus.clearFocus()
            mode = next
            if (listState.firstVisibleItemIndex > 0) listState.requestScrollToItem(1)
        }
    }
    val editQuery = { next: String ->
        onQuery(next)
        if (listState.firstVisibleItemIndex > 0) listState.requestScrollToItem(1)
    }
    val working = if (liveSearch) search.loading else catalog.loading || refresh.isRefreshing
    val saved = if (liveSearch) search.cached else catalog.cached || (!catalog.ready && refresh.isCached)
    val headingStatus = when {
        liveSearch && search.loading -> "Searching Solana pools"
        liveSearch && search.error -> "Live search unavailable"
        liveSearch && search.cached -> "Saved search results"
        liveSearch && search.ready -> "Solana pool search"
        catalog.loading -> "Updating market catalog"
        catalog.ready && catalog.cached -> "Saved market catalog"
        catalog.ready -> catalog.updatedAt?.let { "Catalog updated at ${localTime(it)}" } ?: "Solana market catalog"
        snapshot != null -> "City snapshot · ${localTime(snapshot.updatedAt)}"
        else -> "Awaiting market data"
    }
    val summary = when {
        isQuery && !liveSearch -> "Enter at least $MIN_RADAR_QUERY_LENGTH characters to search beyond loaded pools."
        liveSearch && search.loading -> "Showing matches in loaded pools while live search runs."
        liveSearch && search.error -> "Showing matches in loaded pools."
        liveSearch && search.cached -> "Saved search and loaded catalog matches."
        isQuery -> "Matches across Solana and loaded pools."
        catalog.error && !catalog.ready -> "Showing the latest city snapshot while the market catalog is unavailable."
        mode == RadarMode.All && catalog.ready -> "Loaded Solana pools ranked by 24h volume."
        mode == RadarMode.All -> "City pools ranked by 24h volume while the market catalog loads."
        else -> mode.explanation
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp),
        ) {
            item("title") {
                RadarHeading(headingStatus, working, saved, onRefresh)
            }
            stickyHeader("modes") {
                Column(Modifier.fillMaxWidth().background(Ink).padding(vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    RadarModes(mode, selectMode)
                    if (mode == RadarMode.All) RadarSearch(query, editQuery)
                }
            }
            if (pools.isEmpty()) {
                item("empty") {
                    val unavailable = if (isQuery) liveSearch && search.error else catalog.error && buildings.isEmpty()
                    val loading = working && (isQuery || buildings.isEmpty())
                    RadarEmpty(
                        title = when {
                            loading && isQuery -> "Searching pools"
                            loading -> "Loading Solana pools"
                            unavailable && isQuery -> "Live search unavailable"
                            unavailable -> "Market catalog unavailable"
                            isQuery -> "No matching pools"
                            else -> mode.emptyTitle
                        },
                        detail = when {
                            loading && isQuery -> "Checking the market catalog for this search."
                            loading -> "Fetching the latest Solana market data."
                            unavailable -> "Check your connection and try again."
                            isQuery && !liveSearch -> summary
                            isQuery -> "Try another symbol, token name, mint address or pool address."
                            else -> summary
                        },
                        actionLabel = if (unavailable) "Retry" else "Clear search",
                        onAction = when {
                            unavailable -> ({ onCatalogRetry(liveSearch) })
                            isQuery && !loading -> ({ editQuery("") })
                            else -> null
                        },
                    )
                }
            } else {
                if (leader != null) item("lead") {
                    RadarLead(leader, mode, modifier = Modifier.padding(top = 4.dp),
                        showPoolId = leader.symbol.uppercase(Locale.ROOT) in duplicateSymbols) {
                        onToken(leader.token, leader.pool)
                    }
                }
                val tail = if (leader == null) pools else pools.drop(1)
                item("summary") {
                    RadarSummary(mode, isQuery, summary, count = pools.size, hasRows = tail.isNotEmpty())
                }
                itemsIndexed(tail, key = { _, pool -> pool.pool }) { index, pool ->
                    RadarRow(
                        building = pool,
                        mode = mode,
                        rank = index + if (leader == null) 1 else 2,
                        showPoolId = pool.symbol.uppercase(Locale.ROOT) in duplicateSymbols,
                        last = index == tail.lastIndex,
                        onClick = {
                            focus.clearFocus()
                            onToken(pool.token, pool.pool)
                        },
                    )
                }
            }
        }
        if (provider != null) {
            HorizontalDivider(color = Stroke.copy(alpha = .7f))
            Row(Modifier.fillMaxWidth().background(Ink).padding(horizontal = 20.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Solana pools", color = Muted, style = MaterialTheme.typography.labelSmall)
                Credit(source = provider)
            }
        }
    }
}

private fun withSource(pools: List<CityBuilding>, source: MarketSource?): List<CityBuilding> =
    if (source == null) pools else pools.map { if (it.marketSource == null) it.copy(marketSource = source) else it }

@Composable
private fun RadarHeading(status: String, working: Boolean, saved: Boolean, onRefresh: () -> Unit) {
    val tint = if (saved) Amber else Mint
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Market radar", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge,
                color = Cloud, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.5).sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(6.dp).background(tint, RoundedCornerShape(50)))
                Text(status, color = tint, style = MaterialTheme.typography.bodySmall)
            }
        }
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.size(48.dp).clip(shape).background(Panel).border(1.dp, Stroke, shape)
                .semantics { contentDescription = "Refresh market data" }
                .clickable(enabled = !working, role = Role.Button, onClick = onRefresh),
            contentAlignment = Alignment.Center,
        ) {
            RadarRefreshIcon(if (working) Muted else Mint)
        }
    }
}

@Composable
private fun RadarRefreshIcon(color: Color) {
    Canvas(Modifier.size(21.dp)) {
        val line = 1.6.dp.toPx()
        val diameter = size.width * .67f
        val inset = size.width * .17f
        drawArc(color, -26f, 300f, false, Offset(inset, inset), Size(diameter, diameter),
            style = DrawStroke(width = line, cap = StrokeCap.Round))
        val corner = Offset(size.width * .84f, size.height * .34f)
        drawLine(color, corner, Offset(corner.x - size.width * .19f, corner.y), line, StrokeCap.Round)
        drawLine(color, corner, Offset(corner.x, corner.y - size.height * .19f), line, StrokeCap.Round)
    }
}

@Composable
private fun RadarModes(selected: RadarMode, onSelect: (RadarMode) -> Unit) {
    val frame = RoundedCornerShape(17.dp)
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup()
            .background(Panel, frame).border(1.dp, Stroke, frame).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        RadarMode.entries.forEach { mode ->
            val active = mode == selected
            val shape = RoundedCornerShape(11.dp)
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(shape)
                    .background(if (active) mode.tint else Color.Transparent)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(mode) })
                    .padding(horizontal = 4.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(mode.label, color = if (active) Ink else Cloud, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RadarSearch(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query, onValueChange = { onChange(it.take(MAX_RADAR_QUERY_LENGTH)) }, modifier = Modifier.fillMaxWidth(),
        label = { Text("Find a pool") }, placeholder = { Text("Symbol, name, mint or pool address") },
        singleLine = true, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        leadingIcon = {
            Canvas(Modifier.size(20.dp)) {
                val radius = size.width * .25f
                val center = Offset(size.width * .42f, size.height * .42f)
                drawCircle(Muted, radius, center, style = DrawStroke(1.6.dp.toPx()))
                drawLine(Muted, Offset(size.width * .61f, size.height * .61f), Offset(size.width * .83f, size.height * .83f),
                    1.6.dp.toPx(), StrokeCap.Round)
            }
        },
        trailingIcon = if (query.isEmpty()) null else ({ TextButton(onClick = { onChange("") }) { Text("Clear") } }),
    )
}

@Composable
private fun RadarLead(
    pool: CityBuilding,
    mode: RadarMode,
    showPoolId: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = if (mode == RadarMode.Movers) changeColor(pool.priceChange24h) else mode.tint
    Box(
        modifier.fillMaxWidth().clip(CardShape).background(Panel)
            .background(Brush.horizontalGradient(listOf(Panel, Panel, accent.copy(alpha = .13f))))
            .border(1.dp, accent.copy(alpha = .38f), CardShape)
            .clickable(role = Role.Button, onClickLabel = "Inspect ${pool.symbol} pool", onClick = onClick),
    ) {
        RadarContours(accent, Modifier.matchParentSize())
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Label(mode.leadLabel, accent, Modifier.weight(1f))
                RadarArrow(accent)
            }
            RadarLeadHeadline(pool, mode, accent, showPoolId)
            HorizontalDivider(color = accent.copy(alpha = .20f))
            if (mode == RadarMode.Activity) ActivityBalance(pool)
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RadarMeasure("Liquidity", dollars(pool.liquidityUsd, compact = true), Modifier.weight(1f))
                if (mode == RadarMode.Launches) {
                    RadarMeasure("24h change", radarValue(pool, RadarMode.Movers), Modifier.weight(1f))
                } else RadarMeasure("24h volume", dollars(pool.volume24h, compact = true), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RadarLeadHeadline(pool: CityBuilding, mode: RadarMode, accent: Color, showPoolId: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth / LocalDensity.current.fontScale < 250.dp
        val title: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(pool.symbol, style = MaterialTheme.typography.headlineSmall, letterSpacing = (-.6).sp,
                    color = Cloud, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (showPoolId) "Pool ${shortAddress(pool.pool)}" else pool.name,
                    style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val metric: @Composable (Alignment.Horizontal) -> Unit = { alignment ->
            Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(radarValue(pool, mode), letterSpacing = (-1).sp, color = accent,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace, maxLines = 1)
                Text(mode.valueLabel, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (stacked) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            title(Modifier)
            metric(Alignment.Start)
        } else Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            title(Modifier.weight(1f))
            metric(Alignment.End)
        }
    }
}

@Composable
private fun RadarContours(accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val origin = Offset(size.width * .88f, size.height * .35f)
        val interval = size.height * .23f
        for (ring in 1..3) {
            drawCircle(accent.copy(alpha = .12f), interval * ring, origin, style = DrawStroke(1.dp.toPx()))
        }
        drawLine(accent.copy(alpha = .14f), Offset(origin.x, 0f), Offset(origin.x, size.height), 1.dp.toPx())
        drawLine(accent.copy(alpha = .14f), Offset(size.width * .55f, origin.y), Offset(size.width, origin.y), 1.dp.toPx())
    }
}

@Composable
private fun RadarMeasure(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, style = MaterialTheme.typography.bodySmall)
        Text(value, color = Cloud, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ActivityBalance(pool: CityBuilding) {
    val buys = pool.buys1h ?: return
    val sells = pool.sells1h ?: return
    val swaps = pool.swapsLastHour()?.takeIf { it > 0 } ?: return
    val fraction = (buys.toDouble() / swaps).toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${quantity(buys.toLong())} buys", color = Mint, fontSize = 12.sp)
            Text("${quantity(sells.toLong())} sells", color = Coral, fontSize = 12.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(5.dp))) {
            drawRect(Coral.copy(alpha = .8f))
            drawRect(Mint, size = Size(size.width * fraction, size.height))
        }
    }
}

@Composable
private fun RadarSummary(mode: RadarMode, isQuery: Boolean, detail: String, count: Int, hasRows: Boolean) {
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            val title = when {
                isQuery -> "Search results"
                mode == RadarMode.All -> "Pool catalog"
                else -> "Ranked pools"
            }
            Text(title, Modifier.semantics { heading() },
                color = Cloud, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            Text("$count ${if (count == 1) "pool" else "pools"}", color = Muted,
                style = MaterialTheme.typography.bodySmall)
        }
        Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        if (hasRows) Row(
            Modifier.fillMaxWidth().padding(top = 5.dp)
                .background(Panel.copy(alpha = .86f), RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp))
                .padding(start = 12.dp, end = 35.dp, top = 9.dp, bottom = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("POOL")
            Label(mode.valueLabel.uppercase(Locale.ROOT))
        }
    }
}

@Composable
private fun RadarRow(building: CityBuilding, mode: RadarMode, rank: Int, showPoolId: Boolean, last: Boolean, onClick: () -> Unit) {
    val tint = if (mode == RadarMode.Movers) changeColor(building.priceChange24h) else mode.tint
    val shape = if (last) RoundedCornerShape(bottomStart = 15.dp, bottomEnd = 15.dp) else RoundedCornerShape(0.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Panel)) {
        HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = Stroke.copy(alpha = .73f))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp)
                .clickable(role = Role.Button, onClickLabel = "Inspect ${building.symbol} pool", onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text(rank.toString().padStart(2, '0'), color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.widthIn(min = 24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(building.symbol, color = Cloud, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val caption = if (showPoolId) "Pool ${shortAddress(building.pool)}" else building.name
                Text(caption, color = Muted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val value = radarValue(building, mode)
            Text(value, Modifier.clearAndSetSemantics { contentDescription = "${mode.valueLabel}, $value" },
                color = tint, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace, maxLines = 1)
            RadarArrow(Muted)
        }
    }
}

@Composable
private fun RadarArrow(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val x = size.width
        val y = size.height
        drawLine(color, Offset(x * .35f, y * .22f), Offset(x * .64f, y * .50f), 1.5.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(x * .64f, y * .50f), Offset(x * .35f, y * .78f), 1.5.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun RadarEmpty(title: String, detail: String, actionLabel: String, onAction: (() -> Unit)? = null) {
    PanelCard(Modifier.padding(top = 5.dp)) {
        Glyph(PulseTab.Radar, Mint, Modifier.size(27.dp))
        Text(title, color = Cloud, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        Text(detail, color = Muted, style = MaterialTheme.typography.bodyMedium)
        if (onAction != null) TextButton(onAction) { Text(actionLabel) }
    }
}

private fun radarValue(pool: CityBuilding, mode: RadarMode): String = when (mode) {
    RadarMode.Movers -> pool.priceChange24h?.let {
        if (abs(it) >= 100_000.0) String.format(Locale.US, "%+.2g%%", it) else change(it)
    } ?: "—"
    RadarMode.Launches -> pool.ageHours?.let { if (it < 1.0) "<1h" else "${it.toInt()}h" } ?: "—"
    RadarMode.Activity -> pool.swapsLastHour()?.let(::quantity) ?: "—"
    RadarMode.All -> dollars(pool.volume24h, compact = true)
}

private fun quantity(value: Long) = NumberFormat.getIntegerInstance(Locale.US).format(value)

private val RadarMode.label: String get() = when (this) {
    RadarMode.Movers -> "Movers"
    RadarMode.Launches -> "New pools"
    RadarMode.Activity -> "Activity"
    RadarMode.All -> "All pools"
}

private val RadarMode.tint: Color get() = when (this) {
    RadarMode.Movers, RadarMode.All -> Mint
    RadarMode.Launches -> Amber
    RadarMode.Activity -> Lavender
}

private val RadarMode.valueLabel: String get() = when (this) {
    RadarMode.Movers -> "24h change"
    RadarMode.Launches -> "Pool age"
    RadarMode.Activity -> "1h swaps"
    RadarMode.All -> "24h volume"
}

private val RadarMode.leadLabel: String get() = when (this) {
    RadarMode.Movers -> "LARGEST MOVE"
    RadarMode.Launches -> "YOUNGEST POOL"
    RadarMode.Activity -> "MOST ACTIVE"
    RadarMode.All -> "HIGHEST VOLUME"
}

private val RadarMode.explanation: String get() = when (this) {
    RadarMode.Movers -> "Largest absolute 24h price changes in this snapshot."
    RadarMode.Launches -> "Pools opened in the past 48 hours, youngest first."
    RadarMode.Activity -> "Most reported buys and sells in the past hour."
    RadarMode.All -> "Search by symbol, name, mint or pool address."
}

private val RadarMode.emptyTitle: String get() = when (this) {
    RadarMode.Movers -> "No price moves reported"
    RadarMode.Launches -> "No recent pool launches"
    RadarMode.Activity -> "No hourly swaps reported"
    RadarMode.All -> "No pools loaded"
}
