package com.salih.reelskutusu

import android.app.Application
import com.salih.reelskutusu.data.Fb
import com.salih.reelskutusu.data.Notifier

class ReelsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Fb.init(this)
        Notifier.createChannel(this)
        if (Fb.ready) {
            Notifier.schedule(this)
            Fb.auth.currentUser?.let { Notifier.startWatching(this, it.uid) }
        }
    }
}
