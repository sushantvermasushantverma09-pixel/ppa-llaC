package com.example.util

import android.content.Context
import android.provider.ContactsContract
import com.example.data.model.PhonebookContact
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PhonebookContactsHelper {

    private const val WHATSAPP_PROFILE_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    private const val WHATSAPP_VOIP_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"
    private const val WHATSAPP_VIDEO_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.video.call"

    suspend fun loadPhonebookContacts(context: Context): List<PhonebookContact> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val countryIso = PhoneNumberHelper.resolveDefaultCountryIso(context)

        val whatsAppContactIds = HashSet<String>()
        runCatching {
            val mimeSelection = "${ContactsContract.Data.MIMETYPE} IN (?, ?, ?)"
            val mimeArgs = arrayOf(WHATSAPP_PROFILE_MIME, WHATSAPP_VOIP_MIME, WHATSAPP_VIDEO_MIME)
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.CONTACT_ID),
                mimeSelection,
                mimeArgs,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                while (idIdx >= 0 && cursor.moveToNext()) {
                    cursor.getString(idIdx)?.takeIf { it.isNotBlank() }?.let { whatsAppContactIds.add(it) }
                }
            }
        }

        val byHash = LinkedHashMap<String, PhonebookContact>()
        runCatching {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.NUMBER} IS NOT NULL",
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                while (cursor.moveToNext()) {
                    val contactId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                    val rawNumber = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val e164 = PhoneNumberHelper.normalizeToE164(rawNumber, countryIso) ?: continue
                    val hash = PhoneNumberHelper.hashPhoneE164(e164)
                    val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?: rawNumber.trim()
                    val onWhatsApp = contactId.isNotBlank() && whatsAppContactIds.contains(contactId)

                    val existing = byHash[hash]
                    if (existing == null) {
                        byHash[hash] = PhonebookContact(
                            contactId = contactId.ifBlank { hash.take(12) },
                            displayName = displayName.take(60),
                            displayPhone = rawNumber.trim().ifBlank { e164 },
                            normalizedE164 = e164,
                            phoneHash = hash,
                            hasWhatsApp = onWhatsApp
                        )
                    } else if (onWhatsApp && !existing.hasWhatsApp) {
                        byHash[hash] = existing.copy(hasWhatsApp = true)
                    }
                }
            }
        }

        byHash.values.toList()
    }
}
