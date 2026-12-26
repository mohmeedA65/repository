package com.example.data

import com.example.ui.i18n.AppLocalization
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import java.io.IOException

private val ARABIC = Regex("[\\u0621-\\u064A]")

/**
 * What to tell the person about a failure. The app's own messages are shown as they are; a library's
 * English text never is: it becomes what happened and what to do, or [fallbackAr]/[fallbackEn].
 */
fun Throwable.inPlainWords(fallbackAr: String, fallbackEn: String): String {
    val chain = generateSequence(this) { it.cause }.take(6).toList()
    val code = chain.filterIsInstance<FirebaseFirestoreException>().firstOrNull()?.code
    val reason = when {
        code == Code.PERMISSION_DENIED -> AppLocalization.tr("مفيش صلاحية للخطوة دي على حسابك", "your account isn't allowed to do this")
        code == Code.NOT_FOUND -> AppLocalization.tr("ده اتمسح من موبايل تاني", "it was deleted on another phone")
        code == Code.UNAVAILABLE || code == Code.DEADLINE_EXCEEDED || chain.any { it is FirebaseNetworkException || it is IOException } ->
            AppLocalization.tr("النت مقطوع أو ضعيف، جرّب تاني", "the internet is off or weak; try again")
        code == Code.RESOURCE_EXHAUSTED -> AppLocalization.tr("السيرفر عليه ضغط دلوقتي، جرّب بعد شوية", "the server is busy; try again shortly")
        code == Code.ABORTED -> AppLocalization.tr("موبايل تاني كان بيعدّل نفس الحاجة، جرّب تاني", "another phone was changing the same thing; try again")
        code != null -> null
        else -> {
            val own = chain.firstOrNull { it is IllegalArgumentException || it is IllegalStateException }?.message.orEmpty()
            if (own.isNotBlank() && (AppLocalization.isEnglish() || ARABIC.containsMatchIn(own))) return own
            null
        }
    }
    val fallback = AppLocalization.tr(fallbackAr, fallbackEn)
    return if (reason == null) fallback else "$fallback: $reason"
}
