package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.google.firebase.auth.auth
import com.example.auth.onGoogleSignInClicked
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.PlayfairDisplayFontFamily

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    appLanguage: AppLanguage = AppLanguage.ARABIC,
    onLanguageChange: (AppLanguage) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val studioTheme = LocalStudioTheme.current

    var isLoading by remember { mutableStateOf(false) }
    var isCheckingAutoSignIn by remember { mutableStateOf(true) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                isCheckingAutoSignIn = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isCheckingAutoSignIn = false
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        studioTheme.heroStart,
                        studioTheme.heroEnd,
                        MaterialTheme.colorScheme.background
                    ),
                    startY = 0f,
                    endY = 1200f
                )
            )
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(
                    onClick = {
                        onLanguageChange(if (appLanguage.isEnglish) AppLanguage.ARABIC else AppLanguage.ENGLISH)
                    },
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.65f)),
                    modifier = Modifier.testTag("auth_language_toggle")
                ) {
                    Text(
                        text = if (appLanguage.isEnglish) "العربية" else "English",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Custom Studio Emblem
            Surface(
                shape = RoundedCornerShape(28.dp),
                shadowElevation = 14.dp,
                border = BorderStroke(1.5.dp, studioTheme.heroAccent.copy(alpha = 0.7f)),
                color = studioTheme.heroStart
            ) {
                Image(
                    painter = painterResource(id = R.drawable.farouk_studio_icon_1795823097112),
                    contentDescription = tr("استوديو فاروق", "Farouk Studio"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(104.dp)
                        .clip(RoundedCornerShape(28.dp))
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = tr("استوديو فاروق", "Farouk Studio"),
                style = MaterialTheme.typography.displayMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.studio_english_subtitle),
                fontFamily = PlayfairDisplayFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 2.5.sp,
                color = studioTheme.heroAccent,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Main Auth Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = tr("إدارة الاستوديو الاحترافية", "Professional Studio Management"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = tr(
                            "سجّل الدخول بحساب Google لمزامنة الحجوزات والإيصالات بأمان على السحابة",
                            "Sign in with Google to securely sync your bookings and receipts across devices"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AuthFeaturePill(
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            text = tr(
                                "إصدار إيصالات حجز فاخرة ومشاركتها كصورة وواتساب",
                                "Create studio-grade booking receipts and share via WhatsApp or PNG"
                            )
                        )
                        AuthFeaturePill(
                            icon = Icons.Outlined.EventAvailable,
                            text = tr(
                                "متابعة العملاء والعربون والمبالغ المتبقية لحظياً",
                                "Track clients, deposits, and remaining balances in real time"
                            )
                        )
                        AuthFeaturePill(
                            icon = Icons.Outlined.NotificationsActive,
                            text = tr(
                                "تنبيهات وإشعارات تلقائية قبل اقتراب موعد كل سيشن",
                                "Automatic reminders and notifications ahead of every session"
                            )
                        )
                    }

                    if (errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            errorMessage = null
                            isLoading = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isLoading = false
                                    onAuthSuccess()
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isLoading = false
                                }
                            )
                        },
                        enabled = !isLoading && !isCheckingAutoSignIn,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("google_sign_in_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        )
                    ) {
                        if (isLoading || isCheckingAutoSignIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = studioTheme.onAccent,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = tr("جاري التحقق من الحساب...", "Verifying account..."),
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Text(
                                text = tr("تسجيل الدخول بحساب Google", "Continue with Google"),
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }

                    if (com.example.auth.FirebaseEmulatorSetup.isEnabled) {
                        // Local test build only: sign in with a test account on the Auth emulator.
                        var testEmail by rememberSaveable { mutableStateOf("") }
                        var testPassword by rememberSaveable { mutableStateOf("") }
                        androidx.compose.material3.OutlinedTextField(
                            value = testEmail,
                            onValueChange = { testEmail = it.trim() },
                            label = { Text("Test email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("test_email_input")
                        )
                        androidx.compose.material3.OutlinedTextField(
                            value = testPassword,
                            onValueChange = { testPassword = it },
                            label = { Text("Test password") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("test_password_input")
                        )
                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                isLoading = true
                                com.google.firebase.Firebase.auth.signInWithEmailAndPassword(testEmail, testPassword)
                                    .addOnSuccessListener {
                                        isLoading = false
                                        onAuthSuccess()
                                    }
                                    .addOnFailureListener { e ->
                                        isLoading = false
                                        errorMessage = e.message
                                    }
                            },
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth().testTag("test_sign_in_button")
                        ) { Text("Test sign-in (emulator)") }
                    }

                    Text(
                        text = tr(
                            "بياناتك محمية ومزامنة تلقائياً عبر السحابة",
                            "Your data is secured and synced automatically in the cloud"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AuthFeaturePill(icon: ImageVector, text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LocalStudioTheme.current.accent,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
