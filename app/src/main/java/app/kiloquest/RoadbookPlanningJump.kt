package app.kiloquest

/** Missing speed is normal in planning mode; hide this UI during guidance or known motion. */
internal fun roadbookPlanningJumpIndex(
    stageCount: Int,
    currentStage: Int?,
    navigating: Boolean,
    speedKmh: Int?,
): Int? =
    currentStage?.takeIf { !navigating && (speedKmh ?: 0) <= 0 && it in 0 until stageCount }
