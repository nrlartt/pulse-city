package com.pulsecity.app.city

/** Visual construction states for new pools. Progress represents current liquidity, rather than time. */
internal enum class ConstructionStage(
    val title: String,
    val description: String,
    val progress: Float?,
    val completedBands: Int,
) {
    Unknown("Liquidity unavailable", "Pool liquidity is unavailable.", null, 0),
    Foundation("Foundation", "Pool liquidity below $1K.", .25f, 1),
    Framing("Framing", "Pool liquidity from $1K to under $10K.", .60f, 2),
    FittingOut("Fitting out", "Pool liquidity of $10K or more.", .90f, 3);

    companion object {
        fun forLiquidity(liquidityUsd: Double?): ConstructionStage = when {
            liquidityUsd == null || !liquidityUsd.isFinite() || liquidityUsd < 0.0 -> Unknown
            liquidityUsd < 1_000.0 -> Foundation
            liquidityUsd < 10_000.0 -> Framing
            else -> FittingOut
        }
    }
}
