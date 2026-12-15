package com.salih.reelskutusu.data

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.salih.reelskutusu.BuildConfig

/** Firebase'i google-services.json olmadan, firebase.properties'teki değerlerle başlatır. */
object Fb {
    var ready = false
        private set

    fun init(ctx: Context) {
        if (ready) return
        if (BuildConfig.FB_API_KEY.isBlank() || BuildConfig.FB_APP_ID.isBlank() || BuildConfig.FB_PROJECT_ID.isBlank()) return
        if (FirebaseApp.getApps(ctx).isEmpty()) {
            val opts = FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FB_API_KEY)
                .setApplicationId(BuildConfig.FB_APP_ID)
                .setProjectId(BuildConfig.FB_PROJECT_ID)
                .build()
            FirebaseApp.initializeApp(ctx, opts)
        }
        ready = true
    }

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
}
