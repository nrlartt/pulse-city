package com.pulsecity.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pulsecity.app.city.ConstructionStage

@Composable
internal fun CitySceneGuide(modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().clip(CardShape).background(Panel).border(1.dp, Stroke, CardShape)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide guide" else "Show guide") { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(PulseTab.City, Muted, Modifier.size(22.dp))
            Text("Read the skyline", Modifier.weight(1f), color = Cloud, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Canvas(Modifier.size(18.dp)) {
                val middle = size.width * .5f
                val tip = size.height * if (expanded) .35f else .65f
                val shoulder = size.height - tip
                val line = 1.7.dp.toPx()
                drawLine(Muted, Offset(size.width * .24f, shoulder), Offset(middle, tip), line, StrokeCap.Round)
                drawLine(Muted, Offset(middle, tip), Offset(size.width * .76f, shoulder), line, StrokeCap.Round)
            }
        }
        if (expanded) {
            HorizontalDivider(color = Stroke)
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GuideItem(SceneMark.Height, "Tower height", "Taller towers traded more in the past 24 hours.")
                GuideItem(SceneMark.Footprint, "Building footprint", "Wider buildings represent pools with more liquidity.")
                GuideItem(SceneMark.Roof, "Roof beacon", "Marks a market signal in a pool you watch.")
                GuideItem(SceneMark.Scaffold, "Scaffold bands", "More filled bands mean greater liquidity in a new pool.")
            }
        }
    }
}

private enum class SceneMark { Height, Footprint, Roof, Scaffold }

@Composable
internal fun PoolConstruction(stage: ConstructionStage, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Ink)
            .padding(horizontal = 9.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SceneIcon(SceneMark.Scaffold, Modifier.size(34.dp), completedBands = stage.completedBands)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stage.title, color = if (stage == ConstructionStage.Unknown) Muted else Amber,
                fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (stage != ConstructionStage.Unknown) {
                Text(stage.description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}

@Composable
private fun GuideItem(mark: SceneMark, title: String, description: String) {
    Row(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SceneIcon(mark, Modifier.size(38.dp).background(Ink, RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = Cloud, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun SceneIcon(mark: SceneMark, modifier: Modifier, completedBands: Int = ConstructionStage.FittingOut.completedBands) {
    Canvas(modifier) {
        fun point(x: Float, y: Float) = Offset(x * size.width, y * size.height)
        fun tower(x: Float, top: Float, width: Float, color: Color) {
            val bounds = Size(size.width * width, size.height * (.78f - top))
            drawRect(color.copy(alpha = .16f), point(x, top), bounds)
            drawRect(color, point(x, top), bounds, style = Outline(1.1.dp.toPx()))
        }
        when (mark) {
            SceneMark.Height -> {
                tower(.19f, .49f, .18f, Muted)
                tower(.41f, .37f, .18f, Muted)
                tower(.63f, .21f, .18f, Mint)
            }
            SceneMark.Footprint -> {
                tower(.18f, .3f, .16f, Muted)
                tower(.45f, .3f, .37f, Mint)
                drawLine(Mint, point(.42f, .86f), point(.85f, .86f), 1.5.dp.toPx(), StrokeCap.Round)
            }
            SceneMark.Roof -> {
                tower(.34f, .44f, .32f, Lavender)
                drawLine(Lavender, point(.5f, .31f), point(.5f, .44f), 1.3.dp.toPx())
                drawCircle(Lavender.copy(alpha = .28f), size.width * .13f, point(.5f, .24f))
                drawCircle(Lavender, size.width * .055f, point(.5f, .24f))
            }
            SceneMark.Scaffold -> {
                tower(.23f, .22f, .54f, if (completedBands > 0) Amber else Muted)
                listOf(.64f, .50f, .36f).forEachIndexed { index, y ->
                    val color = if (index < completedBands) Amber else Muted.copy(alpha = .45f)
                    drawLine(color, point(.19f, y), point(.81f, y), 1.45.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}
