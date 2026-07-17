package com.example.finguard.data.auth

import android.content.Context

/**
 * The authenticated bank-user session for the FinGuard app.
 *
 * After the OTP login (account number → OTP → verify) the bank returns a signed
 * session JWT plus the user's account/identity; we persist it here. This is the
 * single source of truth other engines read to know **who is protected**:
 *  - DAL freezes [accountNumber] server-side (set on login via `DalConfig`).
 *  - the chatbot attributes complaints to [fullName] / [mobileNumber] / account.
 *
 * Stored in SharedPreferences (the token is a bearer string). The dormant Room
 * `AuthEntity`/`AuthDao` remain reserved for a future Central-Server device
 * session; this manager is the app-login session.
 */
object AuthManager {

    private const val PREFS = "auth_session"
    private const val KEY_TOKEN = "token"
    private const val KEY_ACCOUNT = "account_number"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_NAME = "full_name"
    private const val KEY_MOBILE = "mobile"
    private const val KEY_SINCE = "signed_in_at"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    data class Session(
        val token: String,
        val accountNumber: String,
        val userId: String,
        val fullName: String?,
        val mobileNumber: String?
    )

    fun isLoggedIn(context: Context): Boolean =
        !prefs(context).getString(KEY_TOKEN, null).isNullOrBlank()

    fun save(context: Context, session: Session) {
        prefs(context).edit()
            .putString(KEY_TOKEN, session.token)
            .putString(KEY_ACCOUNT, session.accountNumber)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_NAME, session.fullName)
            .putString(KEY_MOBILE, session.mobileNumber)
            .putLong(KEY_SINCE, System.currentTimeMillis())
            .apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    fun current(context: Context): Session? {
        val p = prefs(context)
        val token = p.getString(KEY_TOKEN, null) ?: return null
        val account = p.getString(KEY_ACCOUNT, null) ?: return null
        val userId = p.getString(KEY_USER_ID, null) ?: return null
        return Session(
            token = token,
            accountNumber = account,
            userId = userId,
            fullName = p.getString(KEY_NAME, null),
            mobileNumber = p.getString(KEY_MOBILE, null)
        )
    }

    fun accountNumber(context: Context): String? =
        prefs(context).getString(KEY_ACCOUNT, null)?.takeIf { it.isNotBlank() }

    /** Bearer value for authenticated bank calls, e.g. "Bearer eyJ…". */
    fun bearer(context: Context): String? =
        prefs(context).getString(KEY_TOKEN, null)?.let { "Bearer $it" }
}
