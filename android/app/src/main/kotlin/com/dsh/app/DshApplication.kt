package com.dsh.app

import android.app.Application
import com.dsh.app.data.HostStore
import com.dsh.app.runtime.RuntimeManager

class DshApplication : Application() {
    lateinit var runtimeManager: RuntimeManager
        private set
    lateinit var hostStore: HostStore
        private set

    override fun onCreate() {
        super.onCreate()
        runtimeManager = RuntimeManager(this)
        hostStore = HostStore(this)
    }
}
