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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        val rawUri = RawContacts.CONTENT_URI.asSyncAdapter(account)
        val dataUri = Data.CONTENT_URI.asSyncAdapter(account)

        // 1. Upload local changes.
        val localBefore = readRows(provider, account)
        val failedUploads = mutableSetOf<Long>()
        for (row in localBefore.filter { it.needsUpload() }) {
            try {
                if (!uploadIfNeeded(userId, provider, row, rawUri, dataUri, syncResult)) failedUploads += row.rawId
            } catch (e: Exception) {
                Timber.w(e, "Device contacts sync: upload failed")
                syncResult.stats.numIoExceptions++
                failedUploads += row.rawId
            }
        }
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
        val local = readRows(provider, account).filterNot { it.deleted }
        val bySourceId = local.filter { it.sourceId != null }.associateBy { it.sourceId!! }
        val pendingByHash = local.filter { it.sourceId == null && it.pending != null }
            .associateBy { it.pending!!.removePrefix(PENDING_PREFIX) }
            .toMutableMap()

        val protonIds = protonContacts.map { it.id.id }.toSet()
        // Decoding a contact is the slow part of a sync: decode a few at a time.
        val forms = coroutineScope {
            val permits = Semaphore(FORM_FETCH_PARALLELISM)
            protonContacts.map { contact ->
                async { permits.withPermit { contactEditorRepository.getContactForm(userId, contact.id).getOrNull() } }
            }.awaitAll()
        }
        for ((contact, form) in protonContacts.zip(forms)) {
            if (form == null) {
                syncResult.stats.numSkippedEntries++
                continue
            }
            val hash = DeviceContactMapper.hash(form)
            val existing = bySourceId[contact.id.id] ?: pendingByHash.remove(hash)
            val ops = ArrayList<ContentProviderOperation>()
            when {
                existing == null -> {
                    ops += ContentProviderOperation.newInsert(rawUri)
                        .withValue(RawContacts.ACCOUNT_NAME, account.name)
                        .withValue(RawContacts.ACCOUNT_TYPE, account.type)
                        .withValue(RawContacts.SOURCE_ID, contact.id.id)
                        .withValue(RawContacts.SYNC1, hash)
                        .build()
                    ops += DeviceContactMapper.dataOperations(form, null, 0, dataUri)
                    syncResult.stats.numInserts++
                }

                existing.hash == hash && existing.sourceId == contact.id.id -> continue

                else -> {
                    ops += ContentProviderOperation.newUpdate(rawUri.withId(existing.rawId))
                        .withValue(RawContacts.SOURCE_ID, contact.id.id)
                        .withValue(RawContacts.SYNC1, hash)
                        .withValue(RawContacts.SYNC2, null)
                        .withValue(RawContacts.DIRTY, 0)
                        .build()
                    ops += ContentProviderOperation.newDelete(dataUri)
                        .withSelection("${Data.RAW_CONTACT_ID} = ?", arrayOf(existing.rawId.toString()))
                        .build()
                    ops += DeviceContactMapper.dataOperations(form, existing.rawId, null, dataUri)
                    syncResult.stats.numUpdates++
                }
            }
            applyBatch(provider, ops)
        }

        // 3. Device-created contacts whose Proton copy could not be matched were written down as new rows above.
        pendingByHash.values.forEach { row ->
            provider.delete(rawUri.withId(row.rawId), null, null)
        }

        // 4. Contacts deleted in Proton go away from the device too. An empty Proton list while synced rows
        // exist is more likely a not yet loaded address book than a deleted one: keep the rows then.
        val removed = local.filter { it.sourceId != null && it.sourceId !in protonIds }
        if (protonContacts.isEmpty() && removed.isNotEmpty()) {
            Timber.w("Device contacts sync: empty Proton list, keeping ${removed.size} synced contacts")
        } else {
            removed.forEach { row ->
                provider.delete(rawUri.withId(row.rawId), null, null)
                syncResult.stats.numDeletes++
            }
        }
        // 5. Rows deleted on the device whose Proton contact is already gone cannot be deleted remotely: purge them.
        if (protonContacts.isNotEmpty()) {
            readRows(provider, account)
                .filter { it.deleted && it.sourceId != null && it.sourceId !in protonIds }
                .forEach { provider.delete(rawUri.withId(it.rawId), null, null) }
        }

        requestFollowUpIfChangedMeanwhile(account, provider, failedUploads)
        Timber.d("Device contacts sync: done, ${syncResult.stats}")
    }

    private fun LocalRow.needsUpload() = deleted || dirty || (sourceId == null && pending == null)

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

    private suspend fun uploadIfNeeded(
        userId: UserId,
        provider: ContentProviderClient,
        row: LocalRow,
        rawUri: Uri,
        dataUri: Uri,
        syncResult: SyncResult
    ): Boolean {
        when {
            row.deleted -> {
                val deleted = row.sourceId?.let { contactRepository.deleteContact(userId, ContactId(it)).isRight() }
                    ?: true
                if (!deleted) return false
                provider.delete(rawUri.withId(row.rawId), null, null)
                syncResult.stats.numDeletes++
                return true
            }

            row.sourceId == null && row.pending == null -> {
                val form = readForm(provider, row.rawId, dataUri) ?: return true
                if (form.isEmptyContact()) return true
                return saveContactForm.create(userId, form).onRight {
                    // The Proton copy is matched back to this row by hash on download.
                    val proton = contactEditorRepositoryRoundTrip(form)
                    provider.update(
                        rawUri.withId(row.rawId),
                        android.content.ContentValues().apply {
                            put(RawContacts.SYNC2, PENDING_PREFIX + DeviceContactMapper.hash(proton))
                            put(RawContacts.DIRTY, 0)
                        },
                        null, null
                    )
                    syncResult.stats.numInserts++
                }.isRight()
            }

            row.dirty && row.sourceId != null -> {
                val device = readForm(provider, row.rawId, dataUri) ?: return true
                val contactId = ContactId(row.sourceId)
                val proton = contactEditorRepository.getContactForm(userId, contactId).getOrNull() ?: return false
                val merged = DeviceContactMapper.mergeDeviceEdits(proton, device)
                return saveContactForm.update(userId, contactId, merged).onRight {
                    provider.update(
                        rawUri.withId(row.rawId),
                        android.content.ContentValues().apply {
                            put(RawContacts.DIRTY, 0)
                            putNull(RawContacts.SYNC1) // force a rewrite with the saved version
                        },
                        null, null
                    )
                    syncResult.stats.numUpdates++
                }.isRight()
            }

            else -> return true
        }
    }

    /**
     * The form as the SDK will store it. Empty entries are dropped by the SDK, so they are dropped here too
     * before hashing; anything else that differs only means the row is re-created instead of adopted.
     */
    private fun contactEditorRepositoryRoundTrip(form: ContactForm) = form.copy(
        phones = form.phones.filter { it.number.isNotBlank() },
        emails = form.emails.filter { it.address.isNotBlank() },
        addresses = form.addresses.filterNot { it.isBlank },
        notes = form.notes.filter { it.isNotBlank() },
        others = form.others.filter { it.value.isNotBlank() }
    )

    private fun ContactForm.isEmptyContact() = firstName.isBlank() && lastName.isBlank() && displayName.isBlank() &&
        phones.isEmpty() && emails.isEmpty()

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
                    rawId = c.getLong(0),
                    sourceId = c.getString(1),
                    dirty = c.getInt(2) != 0,
                    deleted = c.getInt(3) != 0,
                    hash = c.getString(4),
                    pending = c.getString(5)
                )
            }
        }
        return rows
    }

    private fun readForm(provider: ContentProviderClient, rawId: Long, dataUri: Uri): ContactForm? =
        provider.query(
            dataUri,
            DeviceContactMapper.projection,
            "${Data.RAW_CONTACT_ID} = ?",
            arrayOf(rawId.toString()),
            null
        )?.use { DeviceContactMapper.readForms(it)[rawId] }

    private fun applyBatch(provider: ContentProviderClient, ops: ArrayList<ContentProviderOperation>) {
        if (ops.isNotEmpty()) provider.applyBatch(ops)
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
