package com.salih.reelskutusu.data

import org.json.JSONArray
import org.json.JSONObject

enum class Platform(val label: String, val color: Long) {
    INSTAGRAM("Instagram", 0xFFD62976),
    TIKTOK("TikTok", 0xFF161823),
    YOUTUBE("YouTube", 0xFFFF0033),
    OTHER("Link", 0xFF5B6472);

    companion object {
        fun detect(url: String): Platform {
            val u = url.lowercase()
            return when {
                "instagram.com" in u || "instagr.am" in u -> INSTAGRAM
                "tiktok.com" in u -> TIKTOK
                "youtube.com" in u || "youtu.be" in u -> YOUTUBE
                else -> OTHER
            }
        }

        fun from(name: String?): Platform = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

data class Category(val id: String, val name: String, val createdAt: Long)

data class Item(
    val id: String,
    val url: String,
    val platform: Platform,
    val title: String,
    val note: String,
    val filmName: String,
    val categoryId: String?,
    val addedBy: String,
    val addedByName: String,
    val createdAt: Long,
    val thumb: String?,
    val watched: Boolean,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "url" to url,
        "platform" to platform.name,
        "title" to title,
        "note" to note,
        "filmName" to filmName,
        "categoryId" to categoryId,
        "addedBy" to addedBy,
        "addedByName" to addedByName,
        "createdAt" to createdAt,
        "thumb" to thumb,
        "watched" to watched,
    )

    fun toJson(includeThumb: Boolean = true): JSONObject = JSONObject().apply {
        put("id", id)
        put("url", url)
        put("platform", platform.name)
        put("title", title)
        put("note", note)
        put("filmName", filmName)
        put("categoryId", categoryId ?: JSONObject.NULL)
        put("addedBy", addedBy)
        put("addedByName", addedByName)
        put("createdAt", createdAt)
        if (includeThumb && thumb != null) put("thumb", thumb)
        put("watched", watched)
    }

    companion object {
        fun fromMap(id: String, m: Map<String, Any?>): Item = Item(
            id = id,
            url = m["url"] as? String ?: "",
            platform = Platform.from(m["platform"] as? String),
            title = m["title"] as? String ?: "",
            note = m["note"] as? String ?: "",
            filmName = m["filmName"] as? String ?: "",
            categoryId = m["categoryId"] as? String,
            addedBy = m["addedBy"] as? String ?: "",
            addedByName = m["addedByName"] as? String ?: "",
            createdAt = (m["createdAt"] as? Number)?.toLong() ?: 0L,
            thumb = m["thumb"] as? String,
            watched = m["watched"] as? Boolean ?: false,
        )

        fun fromJson(id: String, j: JSONObject): Item = Item(
            id = id,
            url = j.optString("url"),
            platform = Platform.from(j.optString("platform")),
            title = j.optString("title"),
            note = j.optString("note"),
            filmName = j.optString("filmName"),
            categoryId = if (j.isNull("categoryId")) null else j.optString("categoryId"),
            addedBy = j.optString("addedBy"),
            addedByName = j.optString("addedByName"),
            createdAt = j.optLong("createdAt"),
            thumb = if (j.has("thumb")) j.optString("thumb") else null,
            watched = j.optBoolean("watched"),
        )
    }
}

fun List<Category>.toJson(): JSONArray = JSONArray().also { a ->
    forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("createdAt", it.createdAt)) }
}

fun categoriesFromJson(s: String): List<Category> {
    val a = JSONArray(s)
    return (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Category(o.getString("id"), o.getString("name"), o.optLong("createdAt"))
    }
}

private val urlRegex = Regex("""https?://[^\s"'<>]+""")

/** Paylaşılan metnin içinden ilk linki çıkarır (Instagram/TikTok link + yazı gönderebiliyor). */
fun extractUrl(text: String?): String? = text?.let { urlRegex.find(it)?.value?.trimEnd('.', ',', ')', ']') }
