package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun mapFirestoreCodeNameToUyghur(codeName: String?): String? = when (codeName) {
    "PERMISSION_DENIED" ->
        "رۇخسەت يېتەرلىك ئەمەس. گىمەئىل ھېساباتىڭىز بىلەن قايتا كىرىپ سىناڭ."
    "NOT_FOUND" ->
        "تەلەپ قىلىنغان يىغىن ياكى ھۆججەت تېپىلمىدى. يىغىن كودىنى تەكشۈرۈڭ."
    "UNAVAILABLE", "DEADLINE_EXCEEDED" ->
        "تور ئۇلىنىشى ئاجىز ياكى ئۈزۈلۈپ قالدى. تورنى تەكشۈرۈپ قايتا سىناڭ."
    "RESOURCE_EXHAUSTED" ->
        "مۇلازىمەتنىڭ كۈندىلىك سانلىق مەلۇمات چېكى توشتى. سەل تۇرۇپ سىناڭ."
    "ALREADY_EXISTS" ->
        "بۇ يىغىن كودى ئاللىقاچان مەۋجۇت، باشقا كود بىلەن سىناڭ."
    else -> null
}

/**
 * Maps internal technical exceptions into clear, actionable literary Uyghur messages.
 */
fun Throwable.toUyghurErrorMessage(): String {
    val firestoreCode = generateSequence(this) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
        ?.code
        ?.name

    return mapFirestoreCodeNameToUyghur(firestoreCode) ?: run {
        val msg = message.orEmpty()
        if (msg.contains("UYGHUR_MSG:")) {
            msg.substringAfter("UYGHUR_MSG:")
        } else {
            "مەشغۇلاتنى تاماملىغىلى بولمىدى. تور ھالىتىنى تەكشۈرۈپ قايتا سىناڭ."
        }
    }
}
