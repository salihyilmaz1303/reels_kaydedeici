package com.salih.reelskutusu.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestoreException
import com.salih.reelskutusu.data.Category
import com.salih.reelskutusu.data.Fb
import com.salih.reelskutusu.data.Item
import com.salih.reelskutusu.data.LinkMeta
import com.salih.reelskutusu.data.Notifier
import com.salih.reelskutusu.data.Platform
import com.salih.reelskutusu.data.Prefs
import com.salih.reelskutusu.data.SharedRepo
import com.salih.reelskutusu.data.Updater
import com.salih.reelskutusu.data.VaultRepo
import com.salih.reelskutusu.data.toJson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.SecretKey

sealed interface VaultState {
    data object Loading : VaultState
    data object NotCreated : VaultState
    data object Locked : VaultState
    data class Open(val key: SecretKey) : VaultState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    val configured = Fb.ready

    private val _user = MutableStateFlow<FirebaseUser?>(if (configured) Fb.auth.currentUser else null)
    val user: StateFlow<FirebaseUser?> = _user.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun clearMessage() { _message.value = null }
    fun say(m: String) { _message.value = m }

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _pendingShare = MutableStateFlow<String?>(null)
    val pendingShare: StateFlow<String?> = _pendingShare.asStateFlow()
    fun setPendingShare(url: String?) { _pendingShare.value = url }

    /** Bu açılıştan önce görülen son an: arkadaşın bundan sonra eklediği kayıtlar "Yeni" sayılır. */
    var seenBefore: Long = Prefs.lastSeen(app)
        private set

    private val shared = if (configured) SharedRepo(Fb.db) else null
    private val onDbError: (Exception) -> Unit = { e -> say(errorText(e)) }

    val categories: StateFlow<List<Category>> = _user.flatMapLatest { u ->
        if (u == null || shared == null) flowOf(emptyList()) else shared.categories(onDbError)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val items: StateFlow<List<Item>?> = _user.flatMapLatest { u ->
        if (u == null || shared == null) flowOf(null) else shared.items(onDbError)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // --- Gizli klasör ---
    private val _vault = MutableStateFlow<VaultState>(VaultState.Loading)
    val vault: StateFlow<VaultState> = _vault.asStateFlow()
    private var vaultRepo: VaultRepo? = null

    val vaultCategories: StateFlow<List<Category>> = _vault.flatMapLatest { v ->
        val r = vaultRepo
        if (v is VaultState.Open && r != null) r.categories(v.key, onDbError) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val vaultItems: StateFlow<List<Item>?> = _vault.flatMapLatest { v ->
        val r = vaultRepo
        if (v is VaultState.Open && r != null) r.items(v.key, onDbError) else flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // --- Uygulama güncellemesi ---
    private val _update = MutableStateFlow<Updater.Update?>(null)
    val update: StateFlow<Updater.Update?> = _update.asStateFlow()
    private val _download = MutableStateFlow<Float?>(null)
    val download: StateFlow<Float?> = _download.asStateFlow()
    private var updateDismissed = false

    fun checkUpdate() {
        if (updateDismissed || _download.value != null) return
        viewModelScope.launch { Updater.check()?.let { _update.value = it } }
    }

    fun dismissUpdate() {
        updateDismissed = true
        _update.value = null
    }

    fun startUpdate() {
        val u = _update.value ?: return
        val ctx = getApplication<Application>()
        if (!Updater.canInstall(ctx)) {
            Updater.openInstallPermission(ctx)
            say("Reels Kutusu'na izin ver, geri dön ve tekrar Güncelle'ye bas")
            return
        }
        viewModelScope.launch {
            try {
                _download.value = 0f
                val file = Updater.download(ctx, u) { _download.value = it }
                _download.value = null
                Updater.install(ctx, file)
            } catch (e: Exception) {
                _download.value = null
                say("Güncelleme indirilemedi, internetini kontrol et")
            }
        }
    }

    private val authListener = FirebaseAuth.AuthStateListener { a ->
        val u = a.currentUser
        if (u?.uid != _user.value?.uid) {
            _user.value = u
            onUserChanged(u)
        }
    }

    private val lifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            // Uygulamadan çıkınca gizli klasör kilitlenir.
            if (_vault.value is VaultState.Open) _vault.value = VaultState.Locked
            Prefs.setLastSeen(getApplication(), System.currentTimeMillis())
        }

        override fun onStart(owner: LifecycleOwner) {
            seenBefore = Prefs.lastSeen(getApplication())
            checkUpdate()
        }
    }

    init {
        if (configured) {
            Fb.auth.addAuthStateListener(authListener)
            onUserChanged(_user.value)
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
    }

    override fun onCleared() {
        if (configured) Fb.auth.removeAuthStateListener(authListener)
        ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
    }

    private fun onUserChanged(u: FirebaseUser?) {
        _vault.value = VaultState.Loading
        vaultRepo = null
        if (u == null) {
            Notifier.stopWatching()
            return
        }
        vaultRepo = VaultRepo(Fb.db, u.uid)
        Notifier.startWatching(getApplication(), u.uid)
        Notifier.schedule(getApplication())
        refreshVaultState()
    }

    fun refreshVaultState() {
        val r = vaultRepo ?: return
        if (_vault.value is VaultState.Open) return
        viewModelScope.launch {
            _vault.value = try {
                if (r.exists()) VaultState.Locked else VaultState.NotCreated
            } catch (e: Exception) {
                say(errorText(e)); VaultState.Locked
            }
        }
    }

    // --- Giriş ---
    fun signIn(email: String, password: String) = launchOp {
        Fb.auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    fun register(name: String, email: String, password: String) = launchOp {
        val res = Fb.auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val u = res.user ?: return@launchOp
        u.updateProfile(userProfileChangeRequest { displayName = name.trim() }).await()
        shared?.saveProfile(u.uid, name.trim())
        _user.value = Fb.auth.currentUser
    }

    fun resetPassword(email: String) = launchOp {
        Fb.auth.sendPasswordResetEmail(email.trim()).await()
        say("Şifre sıfırlama e-postası gönderildi.")
    }

    fun signOut() {
        Notifier.stopWatching()
        _vault.value = VaultState.Loading
        Fb.auth.signOut()
    }

    val myName: String get() = _user.value?.displayName?.takeIf { it.isNotBlank() }
        ?: _user.value?.email?.substringBefore('@') ?: "Ben"

    // --- Ortak alan ---
    fun addCategory(name: String, priv: Boolean) = launchOp {
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return@launchOp
        if (priv) {
            val key = openKey() ?: return@launchOp
            val list = vaultCategories.value + Category(java.util.UUID.randomUUID().toString(), n, System.currentTimeMillis())
            vaultRepo!!.saveCategories(key, list)
        } else {
            shared!!.addCategory(n, _user.value!!.uid)
        }
    }

    fun renameCategory(id: String, name: String, priv: Boolean) = launchOp {
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return@launchOp
        if (priv) {
            val key = openKey() ?: return@launchOp
            vaultRepo!!.saveCategories(key, vaultCategories.value.map { if (it.id == id) it.copy(name = n) else it })
        } else {
            shared!!.renameCategory(id, n)
        }
    }

    fun deleteCategory(id: String, priv: Boolean) = launchOp {
        if (priv) {
            val key = openKey() ?: return@launchOp
            vaultRepo!!.clearCategory(key, vaultItems.value.orEmpty(), id)
            vaultRepo!!.saveCategories(key, vaultCategories.value.filter { it.id != id })
        } else {
            shared!!.deleteCategory(id)
        }
    }

    /** Yeni kayıt: önce kapak resmi ve başlık alınır, sonra kaydedilir. */
    fun addItem(
        url: String, categoryId: String?, note: String, filmName: String, priv: Boolean,
        onDone: () -> Unit = {},
    ) = launchOp {
        val u = _user.value ?: return@launchOp
        val meta = LinkMeta.fetch(url.trim())
        val base = Item(
            id = "", url = meta.url, platform = Platform.detect(meta.url), title = meta.title,
            note = note.trim(), filmName = filmName.trim(), categoryId = categoryId,
            addedBy = u.uid, addedByName = myName, createdAt = System.currentTimeMillis(),
            thumb = meta.thumb, watched = false,
        )
        if (priv) {
            val key = openKey() ?: return@launchOp
            vaultRepo!!.saveItem(key, base.copy(id = vaultRepo!!.newId()))
            say("Gizli klasöre kaydedildi")
        } else {
            shared!!.saveItem(base.copy(id = shared.newId()))
            say(if (meta.thumb == null) "Kaydedildi (kapak resmi alınamadı)" else "Kaydedildi")
        }
        onDone()
    }

    fun editItem(item: Item, categoryId: String?, note: String, filmName: String, priv: Boolean, onDone: () -> Unit = {}) = launchOp {
        val updated = item.copy(categoryId = categoryId, note = note.trim(), filmName = filmName.trim())
        if (priv) {
            val key = openKey() ?: return@launchOp
            vaultRepo!!.saveItem(key, updated)
        } else {
            shared!!.updateItem(item.id, mapOf("categoryId" to categoryId, "note" to updated.note, "filmName" to updated.filmName))
        }
        onDone()
    }

    fun toggleWatched(item: Item, priv: Boolean) = launchOp {
        if (priv) {
            val key = openKey() ?: return@launchOp
            vaultRepo!!.saveItem(key, item.copy(watched = !item.watched))
        } else {
            shared!!.updateItem(item.id, mapOf("watched" to !item.watched))
        }
    }

    fun deleteItem(item: Item, priv: Boolean) = launchOp {
        if (priv) vaultRepo!!.deleteItem(item.id) else shared!!.deleteItem(item.id)
        say("Silindi")
    }

    /** Ortak bir kaydı gizli klasöre kopyalar. */
    fun copyToVault(item: Item) = launchOp {
        val key = openKey() ?: return@launchOp
        vaultRepo!!.saveItem(key, item.copy(id = vaultRepo!!.newId(), categoryId = null, createdAt = System.currentTimeMillis()))
        say("Gizli klasöre kopyalandı")
    }

    // --- Gizli klasör işlemleri ---
    fun createVault(password: String) = launchOp {
        val r = vaultRepo ?: return@launchOp
        _vault.value = VaultState.Open(r.create(password))
    }

    fun unlockVault(password: String, onWrong: () -> Unit = {}) = launchOp {
        val r = vaultRepo ?: return@launchOp
        val key = r.unlock(password)
        if (key == null) { say("Şifre yanlış"); onWrong() } else _vault.value = VaultState.Open(key)
    }

    fun lockVault() {
        if (_vault.value is VaultState.Open) _vault.value = VaultState.Locked
    }

    private fun openKey(): SecretKey? = (_vault.value as? VaultState.Open)?.key.also {
        if (it == null) say("Önce gizli klasörün kilidini aç")
    }

    // --- Yedek ---
    fun backupJson(): String {
        val o = JSONObject()
        o.put("uygulama", "Reels Kutusu")
        o.put("tarih", System.currentTimeMillis())
        o.put("kategoriler", categories.value.toJson())
        o.put("kayitlar", JSONArray().also { a -> items.value.orEmpty().forEach { a.put(it.toJson(includeThumb = false)) } })
        if (_vault.value is VaultState.Open) {
            o.put("gizliKategoriler", vaultCategories.value.toJson())
            o.put("gizliKayitlar", JSONArray().also { a -> vaultItems.value.orEmpty().forEach { a.put(it.toJson(includeThumb = false)) } })
        }
        return o.toString(2)
    }

    private fun launchOp(block: suspend () -> Unit): Job = viewModelScope.launch {
        _busy.value = true
        try {
            block()
        } catch (e: Exception) {
            say(errorText(e))
        } finally {
            _busy.value = false
        }
    }

    private fun errorText(e: Exception): String = when (e) {
        is FirebaseAuthInvalidUserException -> "Bu e-postayla kayıtlı hesap yok."
        is FirebaseAuthWeakPasswordException -> "Şifre en az 6 karakter olmalı."
        is FirebaseAuthInvalidCredentialsException -> "E-posta veya şifre hatalı."
        is FirebaseAuthUserCollisionException -> "Bu e-posta zaten kayıtlı, giriş yap."
        is FirebaseNetworkException -> "İnternet bağlantısı yok."
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Bu hesabın erişim izni yok. E-postan izin listesinde mi?"
            FirebaseFirestoreException.Code.UNAVAILABLE -> "Sunucuya ulaşılamıyor, internetini kontrol et."
            else -> "Hata: ${e.code}"
        }
        else -> e.message ?: "Bir hata oluştu"
    }
}
