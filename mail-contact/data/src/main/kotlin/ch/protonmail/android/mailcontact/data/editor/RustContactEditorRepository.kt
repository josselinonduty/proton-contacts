/*
 * Copyright (c) 2026 Proton Technologies AG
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

package ch.protonmail.android.mailcontact.data.editor

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import ch.protonmail.android.mailcommon.data.mapper.LocalContactId
import ch.protonmail.android.mailcommon.data.mapper.toDataError
import ch.protonmail.android.mailcommon.domain.model.DataError
import ch.protonmail.android.mailcontact.data.ContactRustCoroutineScope
import ch.protonmail.android.mailcontact.data.mapper.toLocalContactId
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.repository.ContactEditor
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailsession.domain.repository.UserSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import me.proton.core.domain.entity.UserId
import timber.log.Timber
import uniffi.mail_uniffi.ContactCreateWidget
import uniffi.mail_uniffi.ContactDetailsWidget
import uniffi.mail_uniffi.ContactEditWidget
import uniffi.mail_uniffi.ExportContactResult
import uniffi.mail_uniffi.FfiContactCreateEffect
import uniffi.mail_uniffi.FfiContactCreateEffectHandler
import uniffi.mail_uniffi.FfiContactCreateEffectOutput
import uniffi.mail_uniffi.FfiContactDetailsEffect
import uniffi.mail_uniffi.FfiContactDetailsEffectHandler
import uniffi.mail_uniffi.FfiContactDetailsEffectOutput
import uniffi.mail_uniffi.FfiContactDetailsEvent
import uniffi.mail_uniffi.FfiContactDetailsViewModel
import uniffi.mail_uniffi.FfiContactEditEffect
import uniffi.mail_uniffi.FfiContactEditEffectHandler
import uniffi.mail_uniffi.FfiContactEditEffectOutput
import uniffi.mail_uniffi.FfiDecodedContactDetails
import uniffi.mail_uniffi.MailUserSession
import uniffi.mail_uniffi.VoidActionResult
import uniffi.mail_uniffi.exportContact
import uniffi.mail_uniffi.importContact

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Singleton
class RustContactEditorRepository @Inject constructor(
    private val userSessionRepository: UserSessionRepository,
    @ContactRustCoroutineScope private val coroutineScope: CoroutineScope
) : ContactEditorRepository {

    override suspend fun newContact(userId: UserId): Either<DataError, ContactEditor> = withSession(userId) { session ->
        val editor = WidgetContactEditor(coroutineScope)
        val handler = object : FfiContactCreateEffectHandler {
            override suspend fun handle(effect: FfiContactCreateEffect): FfiContactCreateEffectOutput = when (effect) {
                FfiContactCreateEffect.Render -> FfiContactCreateEffectOutput.RENDER.also { editor.onRender() }
                FfiContactCreateEffect.Dismiss -> FfiContactCreateEffectOutput.DISMISS.also { editor.onDismiss() }
                is FfiContactCreateEffect.OnError ->
                    FfiContactCreateEffectOutput.ON_ERROR.also { editor.onError(effect.message) }

                is FfiContactCreateEffect.OnValidationError ->
                    FfiContactCreateEffectOutput.ON_VALIDATION_ERROR.also { editor.onNameMissing() }
            }
        }
        val widget = Either.catch { ContactCreateWidget.newContactCreateWidget(session, handler) }.getOrElse {
            Timber.e(it, "contact-editor: failed to create the contact create widget")
            return@withSession DataError.Local.Other(it.message.orEmpty()).left()
        }
        editor.attach(
            update = { widget.update(it.toFfiContactCreateEvent()) },
            view = { widget.view().toContactForm() },
            destroy = { widget.destroy() }
        )
        editor.right()
    }

    override suspend fun editContact(userId: UserId, contactId: ContactId): Either<DataError, ContactEditor> =
        withSession(userId) { session ->
            val localId = contactId.toLocalContactId()
            val initial = decodeContact(session, localId).getOrElse { return@withSession it.left() }
            val editor = WidgetContactEditor(coroutineScope)
            val handler = object : FfiContactEditEffectHandler {
                override suspend fun handle(effect: FfiContactEditEffect): FfiContactEditEffectOutput = when (effect) {
                    FfiContactEditEffect.Render -> FfiContactEditEffectOutput.RENDER.also { editor.onRender() }
                    FfiContactEditEffect.Dismiss -> FfiContactEditEffectOutput.DISMISS.also { editor.onDismiss() }
                    is FfiContactEditEffect.OnError ->
                        FfiContactEditEffectOutput.ON_ERROR.also { editor.onError(effect.message) }

                    is FfiContactEditEffect.OnValidationError ->
                        FfiContactEditEffectOutput.ON_VALIDATION_ERROR.also { editor.onNameMissing() }
                }
            }
            val widget = Either
                .catch { ContactEditWidget.newContactEditWidget(session, localId, initial, handler) }
                .getOrElse {
                    Timber.e(it, "contact-editor: failed to create the contact edit widget")
                    return@withSession DataError.Local.Other(it.message.orEmpty()).left()
                }
            editor.attach(
                update = { widget.update(it.toFfiContactEditEvent()) },
                view = { widget.view().toContactForm() },
                destroy = { widget.destroy() },
                initial = initial.toContactForm()
            )
            editor.right()
        }

    override suspend fun getContactForm(userId: UserId, contactId: ContactId): Either<DataError, ContactForm> =
        withSession(userId) { session ->
            decodeContact(session, contactId.toLocalContactId()).map { it.toContactForm() }
        }

    override suspend fun importVCard(userId: UserId, vCard: String): Either<DataError, Unit> =
        withSession(userId) { session ->
            when (val result = importContact(session, vCard)) {
                is VoidActionResult.Error -> result.v1.toDataError().left()
                VoidActionResult.Ok -> Unit.right()
            }
        }

    override suspend fun exportVCard(userId: UserId, contactId: ContactId): Either<DataError, String> =
        withSession(userId) { session ->
            when (val result = exportContact(session, contactId.toLocalContactId())) {
                is ExportContactResult.Error -> result.v1.toDataError().left()
                is ExportContactResult.Ok -> result.v1.right()
            }
        }

    /**
     * Decrypts a stored contact through the SDK details widget, which is the only SDK entry point that returns
     * the structured [FfiDecodedContactDetails] the edit widget needs as its initial state.
     */
    private suspend fun decodeContact(
        session: MailUserSession,
        contactId: LocalContactId
    ): Either<DataError, FfiDecodedContactDetails> {
        val handler = object : FfiContactDetailsEffectHandler {
            override suspend fun handle(effect: FfiContactDetailsEffect): FfiContactDetailsEffectOutput =
                when (effect) {
                    FfiContactDetailsEffect.Render -> FfiContactDetailsEffectOutput.Render
                    is FfiContactDetailsEffect.OnError -> FfiContactDetailsEffectOutput.OnError
                    FfiContactDetailsEffect.ListDeviceContacts ->
                        FfiContactDetailsEffectOutput.ListDeviceContacts(emptyList())

                    is FfiContactDetailsEffect.GetDeviceContact -> FfiContactDetailsEffectOutput.GetDeviceContact(null)
                }
        }
        val widget = Either.catch { ContactDetailsWidget.newContactDetailsWidget(session, handler) }.getOrElse {
            Timber.e(it, "contact-editor: failed to create the contact details widget")
            return DataError.Local.Other(it.message.orEmpty()).left()
        }
        return try {
            widget.update(FfiContactDetailsEvent.Open(contactId))
            withTimeoutOrNull(DecodeTimeout) {
                var result: Either<DataError, FfiDecodedContactDetails>? = null
                while (result == null) {
                    when (val view = widget.view()) {
                        is FfiContactDetailsViewModel.Loaded -> result = view.details.right()
                        is FfiContactDetailsViewModel.Failed -> {
                            Timber.e("contact-editor: decoding contact failed: ${view.reason}")
                            result = DataError.Local.Other(view.reason).left()
                        }

                        FfiContactDetailsViewModel.Empty,
                        FfiContactDetailsViewModel.Loading -> delay(PollInterval)
                    }
                }
                result
            } ?: DataError.Remote.Timeout.left()
        } finally {
            widget.destroy()
        }
    }

    private suspend fun <T> withSession(
        userId: UserId,
        block: suspend (MailUserSession) -> Either<DataError, T>
    ): Either<DataError, T> {
        val session = userSessionRepository.getUserSession(userId)?.getRustUserSession()
            ?: return DataError.Local.NoUserSession.left().also {
                Timber.e("contact-editor: no user session")
            }
        return block(session)
    }

    private companion object {

        val DecodeTimeout = 30.seconds
        val PollInterval = 50.milliseconds
    }
}
