package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StudioAccessLinkCodec
import com.example.data.StudioMember
import com.example.data.StudioProfile
import com.example.sync.SheetSyncResult
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson

@Composable
internal fun TeamAccessSubScreen(
    profile: StudioProfile,
    userEmail: String?,
    studioMembers: List<StudioMember>,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String?,
    sharedStudioName: String?,
    isBusy: Boolean,
    accessCodeStatus: SheetSyncResult? = null,
    onApplyAccessCode: (String, () -> Unit) -> Unit,
    onGrantMemberAccess: (String, String, () -> Unit) -> Unit,
    onRevokeMemberAccess: (String) -> Unit,
    onLeaveSharedWorkspace: () -> Unit,
    onOpenSheetsSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()

    var codeInput by rememberSaveable { mutableStateOf("") }
    var memberEmailInput by rememberSaveable { mutableStateOf("") }
    var memberLabelInput by rememberSaveable { mutableStateOf("") }
    var pendingRevokeEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var showLeaveConfirm by rememberSaveable { mutableStateOf(false) }

    val hasSheetsConfigured = profile.googleSheetsUrl.isNotBlank()
    val shareableAccessCode = remember(profile, userEmail) {
        if (profile.googleSheetsUrl.isNotBlank()) {
            StudioAccessLinkCodec.encode(profile, userEmail.orEmpty())
        } else {
            ""
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { SubScreenTopBar(title = "صلاحيات الأجهزة والفريق", onBack = onBack) }

        if (isSharedWorkspace) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = emerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = emerald)
                            Text(
                                text = "أنت تتابع استوديو مشترك بصلاحية كاملة",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = emerald
                            )
                        }
                        Text(
                            text = buildString {
                                append("الاستوديو: ${(sharedStudioName ?: profile.studioName).ifBlank { "استوديو فاروق" }}")
                                if (!sharedOwnerEmail.isNullOrBlank()) {
                                    append("\nحساب المالك: $sharedOwnerEmail")
                                }
                                append("\nحسابك الحالي (${userEmail ?: "Gmail"}) لديه صلاحية كاملة للمتابعة والإضافة والتعديل والحذف.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedButton(
                            onClick = { showLeaveConfirm = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, crimson),
                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("leave_shared_workspace_button")
                        ) {
                            Text("مغادرة الاستوديو المشترك", color = crimson, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Card 1: Instant Access Code via Google Sheets (works immediately with zero Firebase edits)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Link, contentDescription = null, tint = studioTheme.accent)
                        Text(
                            text = "ربط هاتف آخر فورياً (بدون مشاركة حسابك)",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = "يسجّل الهاتف الآخر بحساب Gmail الخاص به، ثم ينسخ ويلصق كود الصلاحية لمزامنة ومتابعة بيانات الاستوديو لحظياً بصلاحية كاملة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (!hasSheetsConfigured) {
                        Surface(
                            color = amber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "لإصدار كود ربط فوري لهذا الجهاز، يجب ربط رابط Google Sheets أولاً من الإعدادات.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = amber,
                                    fontWeight = FontWeight.SemiBold
                                )
                                OutlinedButton(
                                    onClick = onOpenSheetsSettings,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, amber),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = amber, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("فتح إعدادات Google Sheets", color = amber, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Farouk Studio Access Code", shareableAccessCode))
                                    onFeedback("تم نسخ كود الصلاحية ✓ أرسله للهاتف الآخر")
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(46.dp).testTag("copy_access_code_button")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("نسخ الكود", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    val shareMsg = StudioAccessLinkCodec.buildShareMessage(
                                        code = shareableAccessCode,
                                        studioName = profile.studioName
                                    )
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareMsg)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(sendIntent, "إرسال دعوة الربط"))
                                    }.onFailure {
                                        onFeedback("تعذر فتح نافذة المشاركة")
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = studioTheme.accent,
                                    contentColor = studioTheme.onAccent
                                ),
                                modifier = Modifier.weight(1f).height(46.dp).testTag("share_access_code_button")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("إرسال الدعوة", maxLines = 1, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Text(
                        text = "هل وصلك كود صلاحية على هذا الهاتف؟",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.take(4000) },
                        label = { Text("الصق كود الصلاحية أو رابط Google Sheets هنا") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("paste_access_code_input")
                    )
                    if (accessCodeStatus != null) {
                        val statusAccent = if (accessCodeStatus.success) emerald else crimson
                        Surface(
                            color = statusAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("access_code_status_banner")
                        ) {
                            Text(
                                text = accessCodeStatus.message,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusAccent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onApplyAccessCode(codeInput) {
                                codeInput = ""
                            }
                        },
                        enabled = !isBusy && codeInput.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = emerald,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("apply_access_code_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text("تفعيل الربط وجلب البيانات الآن", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Card 2: Direct Real-Time Gmail Sharing via Firestore (Owner only)
        if (!isSharedWorkspace) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.GroupAdd, contentDescription = null, tint = studioTheme.accent)
                            Text(
                                text = "منح صلاحية مباشرة عبر Gmail (مزامنة لحظية)",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "أضف إيميل Gmail الشخصي للهاتف الآخر ليفتح نفس حسابات ومصروفات وإعدادات الاستوديو لحظياً دون استخدام حسابك. يمكنك سحب الصلاحية في أي وقت.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = memberEmailInput,
                            onValueChange = { memberEmailInput = it.take(160) },
                            label = { Text("بريد Gmail للهاتف الآخر (example@gmail.com)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_email_input")
                        )

                        OutlinedTextField(
                            value = memberLabelInput,
                            onValueChange = { memberLabelInput = it.take(80) },
                            label = { Text("الاسم أو الوصف (اختياري — مثال: هاتف المساعد)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_label_input")
                        )

                        Button(
                            onClick = {
                                onGrantMemberAccess(memberEmailInput, memberLabelInput) {
                                    memberEmailInput = ""
                                    memberLabelInput = ""
                                }
                            },
                            enabled = !isBusy && memberEmailInput.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent
                            ),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("grant_member_access_button")
                        ) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("منح صلاحية كاملة للحساب", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            if (studioMembers.isNotEmpty()) {
                item {
                    Text(
                        text = "الحسابات المصرح لها (${studioMembers.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                items(studioMembers, key = { it.memberEmail.ifBlank { it.id } }) { member ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = member.label.ifBlank { member.memberEmail },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (member.label.isNotBlank()) {
                                    Text(
                                        text = member.memberEmail,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "صلاحية كاملة (عرض وإضافة وتعديل وحذف) ✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = emerald,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = { pendingRevokeEmail = member.memberEmail },
                                modifier = Modifier.testTag("revoke_member_${member.memberEmail}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "إلغاء الصلاحية",
                                    tint = crimson
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }

    pendingRevokeEmail?.let { targetEmail ->
        AlertDialog(
            onDismissRequest = { pendingRevokeEmail = null },
            title = { Text("سحب صلاحية الحساب") },
            text = {
                Text("هل تريد إلغاء وصول حساب $targetEmail لبيانات الاستوديو؟ سيتم إيقاف صلاحيته في السحابة فوراً.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRevokeEmail = null
                        onRevokeMemberAccess(targetEmail)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text("إلغاء الصلاحية", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevokeEmail = null }) { Text("تراجع") }
            }
        )
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text("مغادرة الاستوديو المشترك") },
            text = { Text("سيعود التطبيق لعرض بيانات حسابك الشخصي فقط.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirm = false
                        onLeaveSharedWorkspace()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text("مغادرة الآن", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text("تراجع") }
            }
        )
    }
}
