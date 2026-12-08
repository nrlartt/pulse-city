package com.pulsecity.app.city

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConstructionStageTest {
    @Test fun measuredLiquiditySelectsTheExpectedStage() {
        assertEquals(ConstructionStage.Foundation, ConstructionStage.forLiquidity(0.0))
        assertEquals(ConstructionStage.Foundation, ConstructionStage.forLiquidity(999.99))
        assertEquals(ConstructionStage.Framing, ConstructionStage.forLiquidity(1_000.0))
        assertEquals(ConstructionStage.Framing, ConstructionStage.forLiquidity(9_999.99))
        assertEquals(ConstructionStage.FittingOut, ConstructionStage.forLiquidity(10_000.0))
    }

    @Test fun unknownAndInvalidLiquidityDoNotAddVisualProgress() {
        for (value in listOf(null, -0.01, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY)) {
            val stage = ConstructionStage.forLiquidity(value)
            assertEquals(ConstructionStage.Unknown, stage)
            assertNull(stage.progress)
            assertEquals(0, stage.completedBands)
        }
    }

    @Test fun measuredStagesIncreaseTheVisibleCoreAndScaffoldBands() {
        val stages = listOf(ConstructionStage.Foundation, ConstructionStage.Framing, ConstructionStage.FittingOut)
        assertEquals(listOf(1, 2, 3), stages.map(ConstructionStage::completedBands))
        val progress = stages.map { checkNotNull(it.progress) }
        assertTrue(progress.zipWithNext().all { (lower, higher) -> lower in 0f..1f && higher > lower && higher <= 1f })
    }
}
