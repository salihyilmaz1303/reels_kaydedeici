package com.salih.reelskutusu.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.ListenerRegistration
import com.salih.reelskutusu.MainActivity
import com.salih.reelskutusu.R
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

object Notifier {
    private const val CHANNEL = "new_items"
    private var watcher: ListenerRegistration? = null

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Yeni paylaşımlar", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "Arkadaşın yeni bir şey eklediğinde"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<CheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("check-new", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /**
     * Uygulama süreci açık olduğu sürece (arka plana atılmış olsa bile) yeni kayıtları anında dinler
     * ve uygulama ekranda değilse bildirim gösterir. Süreç kapanınca 15 dakikalık kontrol devreye girer.
     */
    fun startWatching(ctx: Context, uid: String) {
        stopWatching()
        val app = ctx.applicationContext
        if (Prefs.lastNotified(app) == 0L) Prefs.setLastNotified(app, System.currentTimeMillis())
        val since = Prefs.lastNotified(app)
        watcher = Fb.db.collection("items").whereGreaterThan("createdAt", since)
            .addSnapshotListener { s, _ ->
                if (s == null) return@addSnapshotListener
                val fresh = s.documentChanges
                    .filter { it.type == DocumentChange.Type.ADDED }
                    .mapNotNull { c -> c.document.data.let { Item.fromMap(c.document.id, it) } }
                    .filter { it.addedBy != uid && it.createdAt > Prefs.lastNotified(app) }
                if (fresh.isEmpty()) return@addSnapshotListener
                val inForeground = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (!inForeground) show(app, fresh)
                Prefs.setLastNotified(app, fresh.maxOf { it.createdAt })
            }
    }

    fun stopWatching() {
        watcher?.remove()
        watcher = null
    }

    fun show(ctx: Context, items: List<Item>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val who = items.first().addedByName.ifBlank { "Arkadaşın" }
        val title = if (items.size == 1) "$who yeni bir şey ekledi" else "$who ${items.size} yeni şey ekledi"
        val text = items.first().let { i ->
            listOf(i.filmName.takeIf { it.isNotBlank() }?.let { "🎬 $it" }, i.note.ifBlank { i.title }.takeIf { it.isNotBlank() })
                .filterNotNull().joinToString(" · ").ifBlank { i.platform.label }
        }
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(0xFFE8364F.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(1001, n)
        } catch (_: SecurityException) {
        }
    }
}

/** Arka planda 15 dakikada bir yeni kayıt var mı diye bakar. */
class CheckWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Fb.init(applicationContext)
        if (!Fb.ready) return Result.success()
        val uid = Fb.auth.currentUser?.uid ?: return Result.success()
        val last = Prefs.lastNotified(applicationContext)
        if (last == 0L) {
            Prefs.setLastNotified(applicationContext, System.currentTimeMillis())
            return Result.success()
        }
        return try {
            val snap = Fb.db.collection("items").whereGreaterThan("createdAt", last).get().await()
            val fresh = snap.documents.mapNotNull { d -> d.data?.let { Item.fromMap(d.id, it) } }
                .filter { it.addedBy != uid }
                .sortedByDescending { it.createdAt }
            if (fresh.isNotEmpty()) {
                Notifier.show(applicationContext, fresh)
                Prefs.setLastNotified(applicationContext, fresh.maxOf { it.createdAt })
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
