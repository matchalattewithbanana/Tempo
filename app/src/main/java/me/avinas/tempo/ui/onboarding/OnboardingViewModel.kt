package me.avinas.tempo.ui.onboarding

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.avinas.tempo.data.analytics.AccessResult
import me.avinas.tempo.data.analytics.AnalyticsTracker
import me.avinas.tempo.data.analytics.BatteryExemptionResult
import me.avinas.tempo.data.analytics.ExemptionResult
import me.avinas.tempo.data.analytics.NotifAccessResult
import me.avinas.tempo.data.analytics.OnboardingAction
import me.avinas.tempo.data.analytics.OnboardingCompleted
import me.avinas.tempo.data.analytics.OnboardingStep
import me.avinas.tempo.data.analytics.OnboardingStepName

val Context.dataStore by preferencesDataStore(name = "settings")

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tracker: AnalyticsTracker
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed")
    private val ongoingStepKey = stringPreferencesKey("onboarding_step")
    private val xiaomiGuidanceShownKey = booleanPreferencesKey("xiaomi_guidance_shown")

    init {
        viewModelScope.launch {
            val preferences = context.dataStore.data.first()
            _uiState.value = OnboardingUiState(
                isLoading = false,
                isOnboardingCompleted = preferences[onboardingCompletedKey] ?: false,
                xiaomiGuidanceShown = preferences[xiaomiGuidanceShownKey] ?: false,
                checkpoint = preferences[ongoingStepKey]
            )
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            context.dataStore.edit { preferences ->
                preferences[onboardingCompletedKey] = true
                preferences.remove(ongoingStepKey)
            }
            _uiState.value = _uiState.value.copy(isOnboardingCompleted = true, checkpoint = null)
        }
    }

    fun saveCheckpoint(step: String) {
        viewModelScope.launch {
            context.dataStore.edit { preferences ->
                if (preferences[onboardingCompletedKey] != true) preferences[ongoingStepKey] = step
            }
        }
    }

    /**
     * Reports leaving a setup step.
     *
     * The `action` is the interesting part: it separates people who read a screen from people
     * who skipped it, which is how a genuine drop-off — or a screen nobody reads — shows up.
     */
    fun onStepLeft(step: OnboardingStepName, action: OnboardingAction, stepMillis: Long) {
        tracker.track(OnboardingStep(step = step, action = action, stepMillis = stepMillis))
    }

    /** How many screens were skipped and how long setup took overall. */
    fun onOnboardingFinished(skippedCount: Int, totalMillis: Long) {
        tracker.track(OnboardingCompleted(skippedCount = skippedCount, totalMillis = totalMillis))
    }

    /**
     * Whether notification access was granted during setup, or deferred.
     *
     * `DEFERRED` is distinct from `DENIED` on purpose: a user who taps "Do it later" has not
     * refused, and conflating the two would make the permission look rejected when it was
     * merely postponed.
     */
    fun onNotifAccess(result: AccessResult) {
        tracker.track(NotifAccessResult(result = result))
    }

    /** Whether the battery-optimisation exemption was applied or skipped. */
    fun onBatteryExemption(result: ExemptionResult) {
        tracker.track(BatteryExemptionResult(result))
    }

    fun markXiaomiGuidanceShown() {
        viewModelScope.launch {
            context.dataStore.edit { preferences ->
                preferences[xiaomiGuidanceShownKey] = true
            }
            _uiState.value = _uiState.value.copy(xiaomiGuidanceShown = true)
        }
    }
}

data class OnboardingUiState(
    val isLoading: Boolean = true,
    val isOnboardingCompleted: Boolean = false,
    val xiaomiGuidanceShown: Boolean = false,
    val checkpoint: String? = null
)
