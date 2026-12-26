package com.cloudx.mrx

import android.app.Application
import com.cloudx.mrx.account.AccountStore
import com.cloudx.mrx.telegram.TelegramClient

class TelegramDriveApp : Application() {

    lateinit var accountStore: AccountStore
        private set

    // Single shared TDLib client wrapper for the whole app — bound to the currently active account.
    lateinit var telegramClient: TelegramClient
        private set

    override fun onCreate() {
        super.onCreate()
        accountStore = AccountStore(this)
        telegramClient = TelegramClient(applicationContext, accountStore.activeAccountId())
    }
}
