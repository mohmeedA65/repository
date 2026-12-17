package com.example.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CONTACT_PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

private fun hasContactPermissions(context: Context): Boolean = CONTACT_PERMISSIONS.all {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/**
 * «حفظ في جهات الاتصال»: asks for contacts access, then saves the client as
 * "name - shoot date". When a contact with the same number exists, asks whether to update it
 * or add a new one. [onResult] gets the message to show.
 */
@Composable
fun SaveToContactsButton(
    clientName: String,
    sessionDateMillis: Long,
    phone1: String,
    phone2: String,
    occasion: String,
    packageName: String,
    location: String,
    onResult: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var duplicates by remember { mutableStateOf<List<ExistingClientContact>>(emptyList()) }
    var pendingDraft by remember { mutableStateOf<ClientContactDraft?>(null) }
    // The Google account this save goes to (null = this phone only)
    var pendingAccount by remember { mutableStateOf<String?>(null) }
    var accountChoices by remember { mutableStateOf<List<String>>(emptyList()) }
    var showSettingsHint by remember { mutableStateOf(false) }

    fun buildDraft(): ClientContactDraft? {
        val draft = ClientContactNaming.draft(clientName, sessionDateMillis, phone1, phone2, occasion, packageName, location)
        if (clientName.isBlank()) {
            onResult(AppLocalization.tr("اكتب اسم العميل الأول", "Enter the client's name first"))
            return null
        }
        if (draft.phones.isEmpty()) {
            onResult(AppLocalization.tr("اكتب رقم تليفون العميل الأول", "Enter the client's phone number first"))
            return null
        }
        return draft
    }

    fun write(draft: ClientContactDraft, updateTarget: ExistingClientContact?, googleAccount: String?) {
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (updateTarget != null) ClientContactStore.update(context, updateTarget, draft, googleAccount)
                    else ClientContactStore.insert(context, draft, googleAccount)
                }
            }
            busy = false
            onResult(
                result.fold(
                    onSuccess = {
                        when {
                            googleAccount != null && updateTarget != null -> AppLocalization.tr(
                                "تم تحديث «${draft.displayName}» وحفظه في حساب Google ‏($googleAccount) ✓",
                                "Updated ${draft.displayName} and saved it to Google ($googleAccount) ✓"
                            )
                            googleAccount != null -> AppLocalization.tr(
                                "تم الحفظ في حساب Google ‏($googleAccount) باسم «${draft.displayName}» ✓",
                                "Saved to Google ($googleAccount) as ${draft.displayName} ✓"
                            )
                            updateTarget != null -> AppLocalization.tr(
                                "تم تحديث جهة الاتصال «${draft.displayName}» على الموبايل ✓ (مفيش حساب Google على الموبايل ده)",
                                "Contact updated on this phone: ${draft.displayName} ✓ (no Google account on this phone)"
                            )
                            else -> AppLocalization.tr(
                                "تم الحفظ على الموبايل باسم «${draft.displayName}» ✓ (مفيش حساب Google على الموبايل ده)",
                                "Saved on this phone as ${draft.displayName} ✓ (no Google account on this phone)"
                            )
                        }
                    },
                    onFailure = { AppLocalization.tr("تعذر الحفظ في جهات الاتصال", "Could not save to contacts") }
                )
            )
        }
    }

    /** Checks for a contact with the same number, then saves into [googleAccount]. */
    fun continueSave(draft: ClientContactDraft, googleAccount: String?) {
        scope.launch {
            busy = true
            val existing = withContext(Dispatchers.IO) {
                runCatching { ClientContactStore.findByPhones(context, draft.phones) }.getOrDefault(emptyList())
            }
            busy = false
            if (existing.isEmpty()) {
                write(draft, null, googleAccount)
            } else {
                pendingDraft = draft
                pendingAccount = googleAccount
                duplicates = existing
            }
        }
    }

    fun saveWithPermission() {
        val draft = buildDraft() ?: return
        scope.launch {
            busy = true
            val choice = withContext(Dispatchers.IO) {
                runCatching { ClientContactStore.chooseAccount(context) }.getOrDefault(ContactAccountChoice.DeviceOnly)
            }
            busy = false
            when (choice) {
                is ContactAccountChoice.Google -> continueSave(draft, choice.accountName)
                ContactAccountChoice.DeviceOnly -> continueSave(draft, null)
                is ContactAccountChoice.AskUser -> {
                    pendingDraft = draft
                    accountChoices = choice.accountNames
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) {
            saveWithPermission()
        } else {
            showSettingsHint = true
        }
    }

    OutlinedButton(
        onClick = {
            if (busy) return@OutlinedButton
            if (buildDraft() == null) return@OutlinedButton
            if (hasContactPermissions(context)) saveWithPermission() else permissionLauncher.launch(CONTACT_PERMISSIONS)
        },
        enabled = !busy,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth().height(46.dp).testTag("save_to_contacts_button")
    ) {
        Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (busy) AppLocalization.tr("جاري الحفظ...", "Saving...") else AppLocalization.tr("حفظ في جهات الاتصال", "Save to Contacts"),
            fontWeight = FontWeight.Bold
        )
    }

    val draft = pendingDraft
    if (draft != null && duplicates.isNotEmpty()) {
        val existing = duplicates.first()
        AlertDialog(
            onDismissRequest = { pendingDraft = null; duplicates = emptyList() },
            title = { Text(AppLocalization.tr("العميل محفوظ قبل كده", "Client already in contacts")) },
            text = {
                Column {
                    Text(
                        AppLocalization.tr(
                            "الرقم ده محفوظ باسم «${existing.displayName}». تحب تحدّث بياناته ولا تعمل جهة اتصال جديدة باسم «${draft.displayName}»؟",
                            "This number is saved as “${existing.displayName}”. Update it, or add a new contact named “${draft.displayName}”?"
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDraft = null
                        duplicates = emptyList()
                        write(draft, existing, pendingAccount)
                    },
                    modifier = Modifier.testTag("contacts_update_existing")
                ) { Text(AppLocalization.tr("تحديث بياناته", "Update it")) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingDraft = null
                        duplicates = emptyList()
                        write(draft, null, pendingAccount)
                    },
                    modifier = Modifier.testTag("contacts_create_new")
                ) { Text(AppLocalization.tr("جهة اتصال جديدة", "New contact")) }
            }
        )
    }

    if (draft != null && accountChoices.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDraft = null; accountChoices = emptyList() },
            title = { Text(AppLocalization.tr("تحفظ العملاء في أنهي حساب Google؟", "Save clients to which Google account?")) },
            text = {
                Column {
                    Text(
                        AppLocalization.tr(
                            "جهات الاتصال هتتحفظ في الحساب ده علشان ما تضيعش لو الموبايل اتغيّر. التطبيق هيفتكر اختيارك.",
                            "Contacts are kept in this account so they survive a new phone. The app remembers your choice."
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    accountChoices.forEach { account ->
                        TextButton(
                            onClick = {
                                accountChoices = emptyList()
                                pendingDraft = null
                                ClientContactStore.rememberGoogleAccount(context, account)
                                continueSave(draft, account)
                            },
                            modifier = Modifier.fillMaxWidth().testTag("contacts_account_$account")
                        ) { Text(account) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingDraft = null; accountChoices = emptyList() }) {
                    Text(AppLocalization.tr("إلغاء", "Cancel"))
                }
            }
        )
    }

    if (showSettingsHint) {
        AlertDialog(
            onDismissRequest = { showSettingsHint = false },
            title = { Text(AppLocalization.tr("محتاجين إذن جهات الاتصال", "Contacts access needed")) },
            text = {
                Text(
                    AppLocalization.tr(
                        "علشان نحفظ العميل لازم تسمح للتطبيق بالوصول لجهات الاتصال. تقدر تفعّله من إعدادات التطبيق ← الأذونات.",
                        "To save the client, allow the app to access contacts in App settings → Permissions."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSettingsHint = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text(AppLocalization.tr("فتح الإعدادات", "Open settings")) }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsHint = false }) { Text(AppLocalization.tr("إلغاء", "Cancel")) }
            }
        )
    }
}
