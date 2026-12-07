package studio.hypertext.curfew.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import javax.inject.Inject

/**
 * Exposes persisted [AppearanceSettings] at the root UI shell so theme changes take effect across
 * every destination without reloading navigation state.
 */
@HiltViewModel
internal class AppearanceViewModel
    @Inject
    constructor(
        preferences: CurfewPreferences,
    ) : ViewModel() {
        val appearance =
            preferences.state
                .map { it.appearance }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppearanceSettings())
    }
