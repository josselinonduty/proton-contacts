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
package ch.protonmail.android.feature.devicecontacts

import android.accounts.Account
import android.content.ContentProviderClient
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.SyncResult
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.ContactMetadata
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailcontact.domain.repository.ContactRepository
import ch.protonmail.android.mailcontact.domain.usecase.SaveContactForm
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import me.proton.core.domain.entity.UserId
import timber.log.Timber

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Two-way sync between the encrypted Proton address book and the device address book.
 *
 * - RawContacts.SOURCE_ID holds the Proton contact id.
 * - RawContacts.SYNC1 holds a hash of the Proton version last written, to skip unchanged contacts.
 * - RawContacts.SYNC2 holds "pending:<hash>" for contacts created on the device and uploaded, until the
 *   Proton copy comes back and the row can adopt its id.
 *
 * Local changes (dirty / deleted / new rows) are uploaded first, then the Proton state is written down.
 */
@Singleton
class DeviceContactsSyncer @Inject constructor(
    private val accounts: DeviceContactsAccounts,
    private val contactRepository: ContactRepository,
    private val contactEditorRepository: ContactEditorRepository,
    private val saveContactForm: SaveContactForm
) {

    private val mutex = Mutex()

    private data class LocalRow(
        val rawId: Long,
        val sourceId: String?,
        val dirty: Boolean,
        val deleted: Boolean,
        val hash: String?,
        val pending: String?
    )

    private data class SyncContext(
        val account: Account,
        val provider: ContentProviderClient,
        val userId: UserId,
        val rawUri: Uri,
        val dataUri: Uri,
        val syncResult: SyncResult
    )

    /**
     * @param uploadOnly true for the syncs Android schedules after another app changed the device copy: only the
     * changed rows are sent to Proton. The resulting Proton change triggers a full sync that writes the merged
     * version back.
     */
    suspend fun sync(
        account: Account,
        provider: ContentProviderClient,
        syncResult: SyncResult,
        uploadOnly: Boolean = false
    ) = mutex.withLock {
        val userId = accounts.userIdOf(account)
        if (userId == null) {
            Timber.w("Device contacts sync: account without user")
            return@withLock
        }
        Timber.d("Device contacts sync: start")
        val context = SyncContext(
            account = account,
            provider = provider,
            userId = userId,
            rawUri = RawContacts.CONTENT_URI.asSyncAdapter(account),
            dataUri = Data.CONTENT_URI.asSyncAdapter(account),
            syncResult = syncResult
        )

        // 1. Upload local changes.
        val failedUploads = uploadLocalChanges(context)
        if (uploadOnly) {
            requestFollowUpIfChangedMeanwhile(account, provider, failedUploads)
            Timber.d("Device contacts sync: upload done, ${syncResult.stats}")
            return@withLock
        }

        // 2. Download the Proton state.
        val protonContacts = contactRepository.observeAllContacts(userId, refresh = true).first()
            .getOrNull()
            ?.filterIsInstance<ContactMetadata.Contact>()
        if (protonContacts == null) {
            syncResult.stats.numIoExceptions++
            return@withLock
        }
        downloadProtonState(context, protonContacts)

        requestFollowUpIfChangedMeanwhile(account, provider, failedUploads)
        Timber.d("Device contacts sync: done, ${syncResult.stats}")
    }

    /** Sends the device changes to Proton. Returns the raw ids that could not be uploaded. */
    @Suppress("TooGenericExceptionCaught") // Any failure must be reported to the sync framework.
    private suspend fun uploadLocalChanges(context: SyncContext): Set<Long> {
        val failed = mutableSetOf<Long>()
        for (row in readRows(context.provider, context.account).filter { it.needsUpload() }) {
            try {
                if (!uploadIfNeeded(context, row)) failed += row.rawId
            } catch (e: Exception) {
                Timber.w(e, "Device contacts sync: upload failed")
                context.syncResult.stats.numIoExceptions++
                failed += row.rawId
            }
        }
        return failed
    }

    private suspend fun downloadProtonState(context: SyncContext, protonContacts: List<ContactMetadata.Contact>) {
        val local = readRows(context.provider, context.account).filterNot { it.deleted }
        val bySourceId = local.mapNotNull { row -> row.sourceId?.let { it to row } }.toMap()
        val pendingByHash = local
            .mapNotNull { row ->
                val pending = row.pending?.takeIf { row.sourceId == null } ?: return@mapNotNull null
                pending.removePrefix(PENDING_PREFIX) to row
            }
            .toMap()
            .toMutableMap()

        val forms = decodeProtonContacts(context.userId, protonContacts)
        for ((contact, form) in protonContacts.zip(forms)) {
            if (form == null) {
                context.syncResult.stats.numSkippedEntries++
                continue
            }
            val hash = DeviceContactMapper.hash(form)
            val existing = bySourceId[contact.id.id] ?: pendingByHash.remove(hash)
            val operations = downloadOperations(context, contact, form, hash, existing) ?: continue
            applyBatch(context.provider, operations)
        }

        // Device-created contacts whose Proton copy could not be matched are dropped: the next Proton change
        // writes them back down from the server copy.
        pendingByHash.values.forEach { row ->
            context.provider.delete(context.rawUri.withId(row.rawId), null, null)
        }

        deleteRowsRemovedFromProton(context, local, protonContacts)
    }

    /** Decoding a contact is the slow part of a sync: decode a few at a time. */
    private suspend fun decodeProtonContacts(
        userId: UserId,
        protonContacts: List<ContactMetadata.Contact>
    ): List<ContactForm?> = coroutineScope {
        val permits = Semaphore(FORM_FETCH_PARALLELISM)
        protonContacts.map { contact ->
            async { permits.withPermit { contactEditorRepository.getContactForm(userId, contact.id).getOrNull() } }
        }.awaitAll()
    }

    /** The provider operations writing [form] for [contact], or null when the device row is already up to date. */
    private fun downloadOperations(
        context: SyncContext,
        contact: ContactMetadata.Contact,
        form: ContactForm,
        hash: String,
        existing: LocalRow?
    ): List<ContentProviderOperation>? = when {
        existing == null -> {
            context.syncResult.stats.numInserts++
            buildList {
                add(
                    ContentProviderOperation.newInsert(context.rawUri)
                        .withValue(RawContacts.ACCOUNT_NAME, context.account.name)
                        .withValue(RawContacts.ACCOUNT_TYPE, context.account.type)
                        .withValue(RawContacts.SOURCE_ID, contact.id.id)
                        .withValue(RawContacts.SYNC1, hash)
                        .build()
                )
                addAll(DeviceContactMapper.dataOperations(form, rawContactId = null, uri = context.dataUri))
            }
        }

        existing.hash == hash && existing.sourceId == contact.id.id -> null

        else -> {
            context.syncResult.stats.numUpdates++
            buildList {
                add(
                    ContentProviderOperation.newUpdate(context.rawUri.withId(existing.rawId))
                        .withValue(RawContacts.SOURCE_ID, contact.id.id)
                        .withValue(RawContacts.SYNC1, hash)
                        .withValue(RawContacts.SYNC2, null)
                        .withValue(RawContacts.DIRTY, 0)
                        .build()
                )
                add(
                    ContentProviderOperation.newDelete(context.dataUri)
                        .withSelection("${Data.RAW_CONTACT_ID} = ?", arrayOf(existing.rawId.toString()))
                        .build()
                )
                addAll(DeviceContactMapper.dataOperations(form, rawContactId = existing.rawId, uri = context.dataUri))
            }
        }
    }

    /**
     * Contacts deleted in Proton go away from the device too. An empty Proton list while synced rows exist is
     * more likely a not yet loaded address book than a deleted one: keep the rows then.
     */
    private fun deleteRowsRemovedFromProton(
        context: SyncContext,
        local: List<LocalRow>,
        protonContacts: List<ContactMetadata.Contact>
    ) {
        val protonIds = protonContacts.map { it.id.id }.toSet()
        val removed = local.filter { it.sourceId != null && it.sourceId !in protonIds }
        if (protonContacts.isEmpty() && removed.isNotEmpty()) {
            Timber.w("Device contacts sync: empty Proton list, keeping ${removed.size} synced contacts")
            return
        }
        removed.forEach { row ->
            context.provider.delete(context.rawUri.withId(row.rawId), null, null)
            context.syncResult.stats.numDeletes++
        }
        // Rows deleted on the device whose Proton contact is already gone cannot be deleted remotely: purge them.
        if (protonContacts.isNotEmpty()) {
            readRows(context.provider, context.account)
                .filter { it.deleted && it.sourceId != null && it.sourceId !in protonIds }
                .forEach { context.provider.delete(context.rawUri.withId(it.rawId), null, null) }
        }
    }

    private fun LocalRow.needsUpload() = deleted || dirty || sourceId == null && pending == null

    /**
     * A change made while this sync ran may have been read before it happened, and Android does not schedule
     * another upload for it: ask for one. Rows that just failed are left to the next periodic sync, so a contact
     * Proton keeps rejecting cannot cause a sync loop.
     */
    private fun requestFollowUpIfChangedMeanwhile(
        account: Account,
        provider: ContentProviderClient,
        failedUploads: Set<Long>
    ) {
        val waiting = runCatching { readRows(provider, account) }.getOrDefault(emptyList())
            .filter { it.needsUpload() && it.rawId !in failedUploads }
        if (waiting.isNotEmpty()) {
            Timber.d("Device contacts sync: ${waiting.size} change(s) arrived during the sync, syncing again")
            accounts.requestSync(account, upload = true)
        }
    }

    private suspend fun uploadIfNeeded(context: SyncContext, row: LocalRow): Boolean = when {
        row.deleted -> deleteRow(context, row)
        row.sourceId == null && row.pending == null -> createRow(context, row)
        row.dirty && row.sourceId != null -> updateRow(context, row)
        else -> true
    }

    private suspend fun deleteRow(context: SyncContext, row: LocalRow): Boolean {
        val deleted = row.sourceId
            ?.let { contactRepository.deleteContact(context.userId, ContactId(it)).isRight() }
            ?: true
        if (!deleted) return false
        context.provider.delete(context.rawUri.withId(row.rawId), null, null)
        context.syncResult.stats.numDeletes++
        return true
    }

    private suspend fun createRow(context: SyncContext, row: LocalRow): Boolean {
        // Nothing worth uploading (a raw contact other apps leave behind, e.g. an empty draft): mark it
        // handled instead of leaving it dirty, which would make every sync retry it.
        val form = readForm(context.provider, row.rawId, context.dataUri)
        if (form == null || form.isEmptyContact()) {
            markHandled(context.provider, context.rawUri, row.rawId)
            return true
        }
        return saveContactForm.create(context.userId, form).onRight {
            // The Proton copy is matched back to this row by hash on download.
            val proton = formAsStoredBySdk(form)
            context.provider.update(
                context.rawUri.withId(row.rawId),
                ContentValues().apply {
                    put(RawContacts.SYNC2, PENDING_PREFIX + DeviceContactMapper.hash(proton))
                    put(RawContacts.DIRTY, 0)
                },
                null, null
            )
            context.syncResult.stats.numInserts++
        }.isRight()
    }

    private suspend fun updateRow(context: SyncContext, row: LocalRow): Boolean {
        val sourceId = row.sourceId ?: return false
        val device = readForm(context.provider, row.rawId, context.dataUri)
        if (device == null) {
            markHandled(context.provider, context.rawUri, row.rawId)
            return true
        }
        val contactId = ContactId(sourceId)
        val proton = contactEditorRepository.getContactForm(context.userId, contactId).getOrNull() ?: return false
        val merged = DeviceContactMapper.mergeDeviceEdits(proton, device)
        return saveContactForm.update(context.userId, contactId, merged).onRight {
            context.provider.update(
                context.rawUri.withId(row.rawId),
                ContentValues().apply {
                    put(RawContacts.DIRTY, 0)
                    putNull(RawContacts.SYNC1) // force a rewrite with the saved version
                },
                null, null
            )
            context.syncResult.stats.numUpdates++
        }.isRight()
    }

    /**
     * The form as the SDK will store it. Empty entries are dropped by the SDK, so they are dropped here too
     * before hashing; anything else that differs only means the row is re-created instead of adopted.
     */
    private fun formAsStoredBySdk(form: ContactForm) = form.copy(
        phones = form.phones.filter { it.number.isNotBlank() },
        emails = form.emails.filter { it.address.isNotBlank() },
        addresses = form.addresses.filterNot { it.isBlank },
        notes = form.notes.filter { it.isNotBlank() },
        others = form.others.filter { it.value.isNotBlank() }
    )

    private fun ContactForm.isEmptyContact(): Boolean {
        if (firstName.isNotBlank() || lastName.isNotBlank() || displayName.isNotBlank()) return false
        if (emails.any { it.address.isNotBlank() } || phones.any { it.number.isNotBlank() }) return false
        if (addresses.any { !it.isBlank } || notes.any { it.isNotBlank() } || others.any { it.value.isNotBlank() }) {
            return false
        }
        return birthday == null && anniversary == null && gender.isNullOrBlank()
    }

    private fun markHandled(
        provider: ContentProviderClient,
        rawUri: Uri,
        rawId: Long
    ) {
        provider.update(
            rawUri.withId(rawId),
            ContentValues().apply { put(RawContacts.DIRTY, 0) },
            null,
            null
        )
    }

    private fun readRows(provider: ContentProviderClient, account: Account): List<LocalRow> {
        val rows = mutableListOf<LocalRow>()
        provider.query(
            RawContacts.CONTENT_URI.asSyncAdapter(account),
            arrayOf(
                RawContacts._ID, RawContacts.SOURCE_ID, RawContacts.DIRTY, RawContacts.DELETED,
                RawContacts.SYNC1, RawContacts.SYNC2
            ),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                rows += LocalRow(
                    rawId = c.getLong(Column.ID),
                    sourceId = c.getString(Column.SOURCE_ID),
                    dirty = c.getInt(Column.DIRTY) != 0,
                    deleted = c.getInt(Column.DELETED) != 0,
                    hash = c.getString(Column.SYNC1),
                    pending = c.getString(Column.SYNC2)
                )
            }
        }
        return rows
    }

    private fun readForm(
        provider: ContentProviderClient,
        rawId: Long,
        dataUri: Uri
    ): ContactForm? {
        return provider.query(
            dataUri,
            DeviceContactMapper.projection,
            "${Data.RAW_CONTACT_ID} = ?",
            arrayOf(rawId.toString()),
            null
        )?.use { DeviceContactMapper.readForms(it)[rawId] }
    }

    private fun applyBatch(provider: ContentProviderClient, ops: List<ContentProviderOperation>) {
        if (ops.isNotEmpty()) provider.applyBatch(ArrayList(ops))
    }

    private object Column {

        const val ID = 0
        const val SOURCE_ID = 1
        const val DIRTY = 2
        const val DELETED = 3
        const val SYNC1 = 4
        const val SYNC2 = 5
    }

    private fun Uri.withId(id: Long): Uri = buildUpon().appendPath(id.toString()).build()

    companion object {

        private const val PENDING_PREFIX = "pending:"
        private const val FORM_FETCH_PARALLELISM = 4

        fun Uri.asSyncAdapter(account: Account): Uri = buildUpon()
            .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(RawContacts.ACCOUNT_NAME, account.name)
            .appendQueryParameter(RawContacts.ACCOUNT_TYPE, account.type)
            .build()
    }
}
