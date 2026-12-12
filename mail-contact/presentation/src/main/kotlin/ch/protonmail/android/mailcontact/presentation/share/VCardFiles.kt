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

package ch.protonmail.android.mailcontact.presentation.share

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import ch.protonmail.android.mailcontact.presentation.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

import java.io.File

/**
 * Shares decrypted vCards with another app. Files are written to a dedicated cache folder which is emptied
 * before every share, so plaintext exports do not accumulate on disk.
 */
object VCardFiles {

    const val MIME_TYPE = "text/x-vcard"
    private const val DIRECTORY = "vcard"

    fun fileName(displayName: String?): String {
        val base = displayName?.replace(Regex("[^\\p{L}\\p{N} ._-]"), "")?.trim()?.take(64)
        return "${base?.takeIf { it.isNotEmpty() } ?: "contacts"}.vcf"
    }

    suspend fun share(
        context: Context,
        fileName: String,
        vCard: String
    ) {
        val uri = withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, DIRECTORY)
            directory.deleteRecursively()
            directory.mkdirs()
            val file = File(directory, fileName)
            file.writeText(vCard)
            FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startSafely(context, Intent.createChooser(intent, context.getString(R.string.contact_details_share_chooser)))
    }

    fun dial(context: Context, number: String) =
        startSafely(context, Intent(Intent.ACTION_DIAL, "tel:${UriEncoding.encode(number)}".toUri()))

    fun sms(context: Context, number: String) =
        startSafely(context, Intent(Intent.ACTION_SENDTO, "smsto:${UriEncoding.encode(number)}".toUri()))

    fun email(context: Context, address: String) =
        startSafely(context, Intent(Intent.ACTION_SENDTO, "mailto:${UriEncoding.encode(address)}".toUri()))

    fun startSafely(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            showNoAppMessage(context, intent.action, e)
        } catch (e: SecurityException) {
            showNoAppMessage(context, intent.action, e)
        }
    }

    private fun showNoAppMessage(
        context: Context,
        action: String?,
        error: Exception
    ) {
        Timber.w(error, "No activity for $action")
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.contact_details_no_app),
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    /** Phone numbers and addresses keep the characters a `tel:`/`mailto:` URI allows unescaped. */
    private object UriEncoding {

        fun encode(value: String): String = android.net.Uri.encode(value, "+@")
    }
}
