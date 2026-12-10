package com.teknorasoft.studylite

import android.app.Application
import com.teknorasoft.studylite.core.Api
import com.teknorasoft.studylite.core.Session
import com.teknorasoft.studylite.core.UpdateJob
import com.teknorasoft.studylite.core.Updater

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Session.init(this)
        Api.init(this)
        Updater.init(this)
        UpdateJob.schedule(this)
    }
}
