package com.example.contacts

import android.content.ContentProviderOperation
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.example.data.StudioDigits
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What gets written to the phone's contacts for one client. Never carries money. */
data class ClientContactDraft(
    val displayName: String,
    val phones: List<String>,
    val note: String
)

/** A contact already on the phone that has one of the client's numbers. */
data class ExistingClientContact(
    val contactId: Long,
    val rawContactId: Long,
    val displayName: String
)

object ClientContactNaming {

    /**
     * "Client name - dd/MM/yyyy", using the shoot date. Only the name and the date: the order's
     * amount or any other detail never goes into the contact's name.
     */
    fun displayName(clientName: String, sessionDateMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val name = clientName.trim().replace(Regex("\\s+"), " ")
        if (sessionDateMillis <= 0L) return name
        val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply { this.timeZone = timeZone }
        val date = fmt.format(Date(sessionDateMillis))
        return if (name.isEmpty()) date else "$name - $date"
    }

    /** Phone numbers to save: Latin digits, no blanks or repeats, at most two. */
    fun cleanPhones(vararg raw: String): List<String> =
        raw.map { StudioDigits.normalizeToLatin(it).filter { c -> c.isDigit() || c == '+' } }
            .filter { it.count(Char::isDigit) >= 6 }
            .distinctBy { it.takeLast(10) }
            .take(2)

    /** The contact note: what the shoot is and where, so the number makes sense later. No money. */
    fun note(occasion: String, packageName: String, location: String): String =
        listOf(occasion, packageName, location)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" • ")
            .take(500)

    fun draft(
        clientName: String,
        sessionDateMillis: Long,
        phone1: String,
        phone2: String = "",
        occasion: String = "",
        packageName: String = "",
        location: String = ""
    ): ClientContactDraft = ClientContactDraft(
        displayName = displayName(clientName, sessionDateMillis),
        phones = cleanPhones(phone1, phone2),
        note = note(occasion, packageName, location)
    )
}

/** Reads and writes the phone's contacts. Needs READ_CONTACTS and WRITE_CONTACTS. */
object ClientContactStore {

    fun findByPhones(context: Context, phones: List<String>): List<ExistingClientContact> {
        val resolver = context.contentResolver
        val found = LinkedHashMap<Long, ExistingClientContact>()
        for (phone in phones) {
            val lookup = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone))
            resolver.query(
                lookup,
                arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val contactId = cursor.getLong(0)
                    if (contactId in found) continue
                    val rawId = firstRawContactId(context, contactId) ?: continue
                    found[contactId] = ExistingClientContact(contactId, rawId, cursor.getString(1).orEmpty())
                }
            }
        }
        return found.values.toList()
    }

    private fun firstRawContactId(context: Context, contactId: Long): Long? =
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID),
            "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
            arrayOf(contactId.toString()),
            null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    /** Creates a new phone contact and returns its raw contact id. */
    fun insert(context: Context, draft: ClientContactDraft): Long {
        val ops = ArrayList<ContentProviderOperation>()
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build()
        ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, draft.displayName)
            .build()
        draft.phones.forEachIndexed { index, phone ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    if (index == 0) ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    else ContactsContract.CommonDataKinds.Phone.TYPE_OTHER
                )
                .build()
        }
        if (draft.note.isNotBlank()) {
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Note.NOTE, draft.note)
                .build()
        }
        val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return results.firstOrNull()?.uri?.lastPathSegment?.toLongOrNull() ?: -1L
    }

    /** Renames an existing contact, adds any missing number and replaces its note. */
    fun update(context: Context, existing: ExistingClientContact, draft: ClientContactDraft) {
        val resolver = context.contentResolver
        val rawId = existing.rawContactId.toString()
        val ops = ArrayList<ContentProviderOperation>()

        val nameSelection = "${ContactsContract.Data.RAW_CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?"
        val hasName = resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            nameSelection,
            arrayOf(rawId, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE),
            null
        )?.use { it.count > 0 } == true
        if (hasName) {
            // Clear the split name parts so the provider rebuilds them from the new display name.
            ops += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(nameSelection, arrayOf(rawId, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE))
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, draft.displayName)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, null)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, null)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.MIDDLE_NAME, null)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.PREFIX, null)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.SUFFIX, null)
                .build()
        } else {
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, existing.rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, draft.displayName)
                .build()
        }

        val savedDigits = HashSet<String>()
        resolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            nameSelection,
            arrayOf(rawId, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
            null
        )?.use { c ->
            while (c.moveToNext()) savedDigits += c.getString(0).orEmpty().filter(Char::isDigit).takeLast(10)
        }
        draft.phones.filter { it.filter(Char::isDigit).takeLast(10) !in savedDigits }.forEach { phone ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, existing.rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone)
                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                .build()
        }

        if (draft.note.isNotBlank()) {
            ops += ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                .withSelection(nameSelection, arrayOf(rawId, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE))
                .build()
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, existing.rawContactId)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Note.NOTE, draft.note)
                .build()
        }
        resolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }
}
