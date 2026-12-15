package com.salih.reelskutusu.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.crypto.AEADBadTagException
import javax.crypto.SecretKey

/** Ortak alan: herkesin gördüğü kategoriler ve kayıtlar. */
class SharedRepo(private val db: FirebaseFirestore) {
    private val cats get() = db.collection("categories")
    private val items get() = db.collection("items")

    fun categories(onError: (Exception) -> Unit): Flow<List<Category>> = callbackFlow {
        val reg = cats.addSnapshotListener { s, e ->
            if (e != null) { onError(e); return@addSnapshotListener }
            if (s != null) trySend(
                s.documents.map {
                    Category(it.id, it.getString("name") ?: "", it.getLong("createdAt") ?: 0L)
                }.sortedBy { it.createdAt }
            )
        }
        awaitClose { reg.remove() }
    }

    fun items(onError: (Exception) -> Unit): Flow<List<Item>> = callbackFlow {
        val reg = items.addSnapshotListener { s, e ->
            if (e != null) { onError(e); return@addSnapshotListener }
            if (s != null) trySend(
                s.documents.mapNotNull { d -> d.data?.let { Item.fromMap(d.id, it) } }
                    .sortedByDescending { it.createdAt }
            )
        }
        awaitClose { reg.remove() }
    }

    suspend fun addCategory(name: String, uid: String) {
        cats.document().set(mapOf("name" to name, "createdAt" to System.currentTimeMillis(), "createdBy" to uid)).await()
    }

    suspend fun renameCategory(id: String, name: String) {
        cats.document(id).update("name", name).await()
    }

    /** Kategoriyi siler; içindeki kayıtlar "Kategorisiz"e düşer. */
    suspend fun deleteCategory(id: String) {
        val inCat = items.whereEqualTo("categoryId", id).get().await()
        val batch = db.batch()
        inCat.documents.forEach { batch.update(it.reference, "categoryId", null) }
        batch.delete(cats.document(id))
        batch.commit().await()
    }

    fun newId(): String = items.document().id

    suspend fun saveItem(item: Item) {
        items.document(item.id).set(item.toMap()).await()
    }

    suspend fun updateItem(id: String, fields: Map<String, Any?>) {
        items.document(id).update(fields).await()
    }

    suspend fun deleteItem(id: String) {
        items.document(id).delete().await()
    }

    suspend fun saveProfile(uid: String, name: String) {
        db.collection("users").document(uid)
            .set(mapOf("name" to name, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
    }
}

/**
 * Gizli klasör: users/{uid}/vault/meta ve users/{uid}/vaultItems altında, yalnızca sahibinin
 * okuyabildiği yerde, şifreyle şifrelenmiş halde durur.
 */
class VaultRepo(private val db: FirebaseFirestore, private val uid: String) {
    private val meta get() = db.collection("users").document(uid).collection("vault").document("meta")
    private val items get() = db.collection("users").document(uid).collection("vaultItems")

    private val check = "reels-kutusu-ok"

    suspend fun exists(): Boolean = meta.get().await().exists()

    suspend fun create(password: String): SecretKey = withContext(Dispatchers.Default) {
        val salt = Crypto.newSalt()
        val key = Crypto.deriveKey(password, salt)
        val (iv, ct) = Crypto.encrypt(key, check)
        val (civ, cct) = Crypto.encrypt(key, emptyList<Category>().toJson().toString())
        meta.set(
            mapOf(
                "salt" to Crypto.b64(salt), "iter" to Crypto.ITERATIONS,
                "checkIv" to iv, "checkCt" to ct, "catsIv" to civ, "catsCt" to cct,
            )
        ).await()
        key
    }

    /** Şifre yanlışsa null döner. */
    suspend fun unlock(password: String): SecretKey? = withContext(Dispatchers.Default) {
        val m = meta.get().await()
        val salt = Crypto.unb64(m.getString("salt") ?: return@withContext null)
        val iter = (m.getLong("iter") ?: Crypto.ITERATIONS.toLong()).toInt()
        val key = Crypto.deriveKey(password, salt, iter)
        try {
            if (Crypto.decrypt(key, m.getString("checkIv")!!, m.getString("checkCt")!!) == check) key else null
        } catch (e: AEADBadTagException) {
            null
        } catch (e: javax.crypto.BadPaddingException) {
            null
        }
    }

    fun categories(key: SecretKey, onError: (Exception) -> Unit): Flow<List<Category>> = callbackFlow {
        val reg = meta.addSnapshotListener { s, e ->
            if (e != null) { onError(e); return@addSnapshotListener }
            val iv = s?.getString("catsIv") ?: return@addSnapshotListener
            val ct = s.getString("catsCt") ?: return@addSnapshotListener
            runCatching { categoriesFromJson(Crypto.decrypt(key, iv, ct)) }.onSuccess { trySend(it) }
        }
        awaitClose { reg.remove() }
    }

    suspend fun saveCategories(key: SecretKey, cats: List<Category>) {
        val (iv, ct) = Crypto.encrypt(key, cats.toJson().toString())
        meta.update(mapOf("catsIv" to iv, "catsCt" to ct)).await()
    }

    fun items(key: SecretKey, onError: (Exception) -> Unit): Flow<List<Item>> = callbackFlow {
        val reg = items.addSnapshotListener { s, e ->
            if (e != null) { onError(e); return@addSnapshotListener }
            if (s != null) trySend(
                s.documents.mapNotNull { d ->
                    runCatching {
                        val json = Crypto.decrypt(key, d.getString("iv")!!, d.getString("ct")!!)
                        Item.fromJson(d.id, org.json.JSONObject(json))
                    }.getOrNull()
                }.sortedByDescending { it.createdAt }
            )
        }
        awaitClose { reg.remove() }
    }

    fun newId(): String = items.document().id

    suspend fun saveItem(key: SecretKey, item: Item) {
        val (iv, ct) = Crypto.encrypt(key, item.toJson().toString())
        items.document(item.id).set(mapOf("iv" to iv, "ct" to ct, "createdAt" to item.createdAt)).await()
    }

    suspend fun deleteItem(id: String) {
        items.document(id).delete().await()
    }

    /** Kategori silinince içindeki gizli kayıtları "Kategorisiz"e taşır. */
    suspend fun clearCategory(key: SecretKey, current: List<Item>, catId: String) {
        current.filter { it.categoryId == catId }.forEach { saveItem(key, it.copy(categoryId = null)) }
    }
}
