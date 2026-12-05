package com.kalmox.app

import android.app.Application
import com.kalmox.app.data.ServerStore
import com.kalmox.app.data.Settings

class KalMoxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServerStore.init(this)
        Settings.init(this)
    }
}
