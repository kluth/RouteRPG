package app.kiloquest

/** An old completion cannot restore a result after a screen, input or request change. */
internal fun ownsPlanCalculation(state: UiState, source: RentalMileageSource, generation: Any): Boolean {
    if (!state.plansScreen || state.navigating || state.remote ||
        state.rentalMileageGeneration !== generation || state.planOpenId != source.planId) return false
    val current = state.plans.firstOrNull { it.id == state.planOpenId } ?: return false
    return rentalMileageSource(current, state.settings.dailyDriveHours) == source
}

internal fun ownedPlanResult(state: UiState): PlanResult? {
    val result = state.planResult ?: return null
    val source = result.mileageSource ?: return null
    val generation = result.mileageGeneration ?: return null
    return result.takeIf { ownsPlanCalculation(state, source, generation) }
}

internal fun displayPlanResult(state: UiState): PlanResult? =
    ownedPlanResult(state) ?: state.planResult?.takeIf {
        state.plansScreen && !state.navigating && !state.remote && state.planOpenId != null &&
            it.mileageGeneration == null && it.error != null && !it.loading
    }
