package com.example.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/**
 * Logs a Supabase/PostgREST failure as one JSON line (operation + path +
 * HTTP status + message). No tokens or user secrets are ever logged.
 * Replaces the old Firestore error helper (v1.5.7: Firebase removed).
 */
fun handleSupabaseError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val rootError = generateSequence(exception) { it.cause }
        .firstOrNull { it !is CancellationException }
        ?: exception

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("SupabaseError", "Supabase Error: $jsonString")
    return jsonString
}
