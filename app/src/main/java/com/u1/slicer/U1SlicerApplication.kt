package com.u1.slicer

import android.app.Application

class U1SlicerApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppForegroundTracker.register()
        com.u1.slicer.printer.BambuTls.initialize(noBackupFilesDir)
        container = AppContainer(this)
    }
}
