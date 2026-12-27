package com.example.data.plugins

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DeviceContact(
    val id: String,
    val displayName: String,
    val phoneNumber: String = "",
    val email: String = ""
)

/**
 * Play-Policy compliant Contacts Plugin Manager:
 * - Primary flow uses zero-permission system Contact Picker (ACTION_PICK on Phone.CONTENT_URI).
 * - Optional device directory search checks/requests READ_CONTACTS at runtime only when requested.
 * - All outbound actions use standard Android Dialer / SMS / Email / Insert intents (no CALL_PHONE / SEND_SMS).
 */
object ContactsPluginManager {

    fun hasReadContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

    fun createPickPhoneContactIntent(): Intent =
        Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

    /**
     * Resolves a contact URI returned by Android's zero-permission Phone Contact Picker.
     */
    suspend fun resolvePickedPhoneUri(context: Context, uri: Uri): DeviceContact? = withContext(Dispatchers.IO) {
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else uri.toString()
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else "Picked Contact"
                    val phone = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                    val email = if (hasReadContactsPermission(context) && id.isNotBlank()) {
                        lookupPrimaryEmail(context, id)
                    } else {
                        ""
                    }
                    return@withContext DeviceContact(
                        id = id.ifBlank { uri.toString() },
                        displayName = name.ifBlank { "Unnamed Contact" },
                        phoneNumber = phone.trim(),
                        email = email
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Queries device contacts (requires runtime READ_CONTACTS permission).
     */
    suspend fun queryDeviceContacts(
        context: Context,
        query: String = "",
        limit: Int = 60
    ): List<DeviceContact> = withContext(Dispatchers.IO) {
        if (!hasReadContactsPermission(context)) return@withContext emptyList()
        val contactsMap = LinkedHashMap<String, DeviceContact>()
        val filter = query.trim()

        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val selection = if (filter.isNotBlank()) {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            } else {
                null
            }
            val selectionArgs = if (filter.isNotBlank()) {
                arrayOf("%$filter%", "%$filter%")
            } else {
                null
            }

            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && contactsMap.size < limit) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    if (id.isBlank() || contactsMap.containsKey(id)) continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                    val phone = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (name.isBlank() && phone.isBlank()) continue
                    contactsMap[id] = DeviceContact(
                        id = id,
                        displayName = name.ifBlank { phone },
                        phoneNumber = phone
                    )
                }
            }

            // Enrich with primary emails in one batch query
            if (contactsMap.isNotEmpty()) {
                val emailProj = arrayOf(
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Email.ADDRESS
                )
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    emailProj,
                    null,
                    null,
                    null
                )?.use { emailCursor ->
                    val idIdx = emailCursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                    val addrIdx = emailCursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                    while (emailCursor.moveToNext()) {
                        val cid = if (idIdx >= 0) emailCursor.getString(idIdx).orEmpty() else continue
                        val existing = contactsMap[cid] ?: continue
                        if (existing.email.isBlank() && addrIdx >= 0) {
                            val addr = emailCursor.getString(addrIdx).orEmpty().trim()
                            if (addr.isNotBlank()) {
                                contactsMap[cid] = existing.copy(email = addr)
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Return whatever contacts were safely read
        }

        contactsMap.values.toList()
    }

    private fun lookupPrimaryEmail(context: Context, contactId: String): String {
        return try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
                "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty().trim() else ""
            }.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun dialContact(context: Context, phone: String): String {
        val clean = phone.trim()
        if (clean.isBlank()) return "This contact has no phone number."
        return try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened dialer for $clean."
        } catch (_: Exception) {
            "No phone dialer available on this device."
        }
    }

    fun smsContact(context: Context, phone: String, presetBody: String = ""): String {
        val clean = phone.trim()
        if (clean.isBlank()) return "This contact has no phone number."
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(clean)}")).apply {
                if (presetBody.isNotBlank()) putExtra("sms_body", presetBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened Messages for $clean."
        } catch (_: Exception) {
            "No SMS messaging app available on this device."
        }
    }

    fun emailContact(context: Context, email: String, subject: String = ""): String {
        val clean = email.trim()
        if (clean.isBlank()) return "This contact has no email address."
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(clean)}")).apply {
                if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened email composer for $clean."
        } catch (_: Exception) {
            "No email app available on this device."
        }
    }

    fun openAddNewContact(context: Context): String {
        return try {
            val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Opened Contacts to add a new contact."
        } catch (_: Exception) {
            "No Contacts app available on this device."
        }
    }
}
