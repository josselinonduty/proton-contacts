/*
 * Copyright (c) 2022 Proton Technologies AG
 * This file is part of Proton Technologies AG and Proton Mail.
 *
 * Proton Mail is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Mail is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Mail. If not, see <https://www.gnu.org/licenses/>.
 */
package ch.protonmail.android.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.protonmail.android.feature.devicecontacts.ContactIntentResolver
import ch.protonmail.android.feature.devicecontacts.DeviceContactsSyncCoordinator
import ch.protonmail.android.navigation.share.NewIntentObserver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

import javax.inject.Inject

/** Turns intents from other apps (dialer, messaging, "add to contacts"...) into in-app navigation. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val newIntentObserver: NewIntentObserver,
    private val contactIntentResolver: ContactIntentResolver,
    private val syncCoordinator: DeviceContactsSyncCoordinator
) : ViewModel() {

    private val navigationChannel = Channel<String>(Channel.BUFFERED)
    val navigation: Flow<String> = navigationChannel.receiveAsFlow()

    init {
        newIntentObserver().onEach { intent ->
            newIntentObserver.consume(intent)
            contactIntentResolver.resolve(intent)?.let { navigationChannel.send(it) }
        }.launchIn(viewModelScope)
    }

    fun onContactsPermissionResult(granted: Boolean) {
        if (granted) viewModelScope.launch { syncCoordinator.onPermissionGranted() }
    }
}
