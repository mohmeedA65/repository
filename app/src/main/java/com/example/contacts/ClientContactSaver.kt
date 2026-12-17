package com.example.contacts

import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.Context
import android.net.Uri
import android.os.Build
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
    val displayName: String,
    /** This contact's copies kept in Google accounts: account name to raw contact id. */
    val googleRawContactIds: Map<String, Long> = emptyMap()
)

/** Where a client's contact is saved: a Google account (backed up), or the phone only. */
sealed class ContactAccountChoice {
    data class Google(val accountName: String) : ContactAccountChoice()
    /** More than one Google account on the phone and none picked yet. */
    data class AskUser(val accountNames: List<String>) : ContactAccountChoice()
    data object DeviceOnly : ContactAccountChoice()
}

object ContactAccountPicker {
    const val GOOGLE_ACCOUNT_TYPE = "com.google"

    /**
     * Saves into Google so contacts survive a lost or reset phone: the account picked before in
     * the app, else the phone's default contacts account if it is Google, else the only Google
     * account. With several and no default, the user picks. With none, the phone only.
     */
    fun pick(googleAccounts: List<String>, systemDefaultGoogle: String?, remembered: String?): ContactAccountChoice {
        val accounts = googleAccounts.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (accounts.isEmpty()) return ContactAccountChoice.DeviceOnly
        accounts.firstOrNull { it.equals(remembered?.trim(), ignoreCase = true) }?.let { return ContactAccountChoice.Google(it) }
        accounts.firstOrNull { it.equals(systemDefaultGoogle?.trim(), ignoreCase = true) }?.let { return ContactAccountChoice.Google(it) }
        if (accounts.size == 1) return ContactAccountChoice.Google(accounts.first())
        return ContactAccountChoice.AskUser(accounts)
    }
}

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
    private const val PREFS = "client_contacts"
    private const val KEY_GOOGLE_ACCOUNT = "google_account"

    fun rememberedGoogleAccount(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GOOGLE_ACCOUNT, null)

    fun rememberGoogleAccount(context: Context, accountName: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_GOOGLE_ACCOUNT, accountName).apply()
    }

    /** Google accounts that keep contacts on this phone. */
    fun googleAccountNames(context: Context): List<String> {
        val names = LinkedHashSet<String>()
        runCatching {
            AccountManager.get(context).getAccountsByType(ContactAccountPicker.GOOGLE_ACCOUNT_TYPE).forEach { names += it.name }
        }
        // Accounts the app is not shown by AccountManager still appear in the contacts tables.
        for (uri in listOf(ContactsContract.Groups.CONTENT_URI, ContactsContract.Settings.CONTENT_URI)) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME),
                    "${ContactsContract.RawContacts.ACCOUNT_TYPE}=?",
                    arrayOf(ContactAccountPicker.GOOGLE_ACCOUNT_TYPE),
                    null
                )?.use { c -> while (c.moveToNext()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { names += it } }
            }
        }
        return names.distinctBy { it.lowercase() }
    }

    /** The phone's own default account for new contacts, when it is a Google account. */
    @Suppress("DEPRECATION")
    fun systemDefaultGoogleAccount(context: Context): String? = runCatching {
        val resolver = context.contentResolver
        when {
            Build.VERSION.SDK_INT >= 36 -> {
                val default = ContactsContract.RawContacts.DefaultAccount.getDefaultAccountForNewContacts(resolver)
                default.account?.takeIf {
                    default.state == ContactsContract.RawContacts.DefaultAccount.DefaultAccountAndState.DEFAULT_ACCOUNT_STATE_CLOUD &&
                        it.type == ContactAccountPicker.GOOGLE_ACCOUNT_TYPE
                }?.name
            }
            Build.VERSION.SDK_INT >= 33 ->
                ContactsContract.Settings.getDefaultAccount(resolver)
                    ?.takeIf { it.type == ContactAccountPicker.GOOGLE_ACCOUNT_TYPE }?.name
            else -> null
        }
    }.getOrNull()

    fun chooseAccount(context: Context): ContactAccountChoice =
        ContactAccountPicker.pick(googleAccountNames(context), systemDefaultGoogleAccount(context), rememberedGoogleAccount(context))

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
                    val raws = rawContacts(context, contactId)
                    val rawId = raws.firstOrNull()?.first ?: continue
                    val google = raws.filter { it.second != null }.associate { it.second!! to it.first }
                    found[contactId] = ExistingClientContact(contactId, rawId, cursor.getString(1).orEmpty(), google)
                }
            }
        }
        return found.values.toList()
    }

    /** A contact's raw contacts: id, and the Google account name when it is kept in one. */
    private fun rawContacts(context: Context, contactId: Long): List<Pair<Long, String?>> =
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(
                ContactsContract.RawContacts._ID,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
                ContactsContract.RawContacts.ACCOUNT_NAME
            ),
            "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
            arrayOf(contactId.toString()),
            null
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val isGoogle = c.getString(1) == ContactAccountPicker.GOOGLE_ACCOUNT_TYPE
                    add(c.getLong(0) to c.getString(2)?.takeIf { isGoogle && it.isNotBlank() })
                }
            }
        }.orEmpty()

    /** Creates a new contact (in [googleAccount] when given, else on the phone) and returns its raw contact id. */
    fun insert(context: Context, draft: ClientContactDraft, googleAccount: String? = null): Long {
        val ops = ArrayList<ContentProviderOperation>()
        addNewRawContactOps(ops, draft, googleAccount)
        val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return results.firstOrNull()?.uri?.lastPathSegment?.toLongOrNull() ?: -1L
    }

    /** Appends the ops that create one raw contact with the draft's data, starting at ops.size. */
    private fun addNewRawContactOps(ops: ArrayList<ContentProviderOperation>, draft: ClientContactDraft, googleAccount: String?) {
        val rawIndex = ops.size
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, googleAccount?.let { ContactAccountPicker.GOOGLE_ACCOUNT_TYPE })
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, googleAccount)
            .build()
        ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, draft.displayName)
            .build()
        draft.phones.forEachIndexed { index, phone ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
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
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIndex)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Note.NOTE, draft.note)
                .build()
        }
    }

    /**
     * Renames an existing contact, adds any missing number and replaces its note. When the contact
     * is only on the phone and [googleAccount] is given, also adds a Google copy joined to it, so
     * the contact is backed up without showing twice.
     */
    fun update(context: Context, existing: ExistingClientContact, draft: ClientContactDraft, googleAccount: String? = null) {
        val resolver = context.contentResolver
        val googleRawId = googleAccount?.let { name ->
            existing.googleRawContactIds.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        }
        val targetRawId = googleRawId ?: existing.rawContactId
        val rawId = targetRawId.toString()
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
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, targetRawId)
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
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, targetRawId)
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
                .withValue(ContactsContract.Data.RAW_CONTACT_ID, targetRawId)
                .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Note.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Note.NOTE, draft.note)
                .build()
        }
        if (googleAccount != null && googleRawId == null) {
            val newRawIndex = ops.size
            addNewRawContactOps(ops, draft, googleAccount)
            ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, existing.rawContactId)
                .withValueBackReference(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, newRawIndex)
                .build()
        }
        resolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }
}
