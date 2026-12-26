package com.cloudx.mrx.setup

import android.content.Context

/**
 * Remembers, per account, whether the recovery phrase step is finished.
 * Only a yes/no flag is stored here. The phrase itself is never saved.
 */
class SetupStore(context: Context) {
    private val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)

    fun isRecoveryDone(accountId: String): Boolean =
        prefs.getBoolean(key(accountId), false)

    fun markRecoveryDone(accountId: String) {
        prefs.edit().putBoolean(key(accountId), true).apply()
    }

    private fun key(accountId: String) = "recovery_done_$accountId"
}
