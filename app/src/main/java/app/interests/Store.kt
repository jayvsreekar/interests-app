package app.interests

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Item(
    val id: Long,
    val url: String,
    val title: String?,
    val details: String?,
    val image: String?,
    /** Null means that the link has no category yet. */
    val category: String?,
    val error: String?,
)

const val OTHER = "Other"

// The AI can only select from a list, so the list must be long. The app shows only the categories in use.
private val STARTER_CATEGORIES = mapOf(
    "Recipes & Cooking" to "How to cook or bake a dish, recipes, kitchen techniques",
    "Restaurants & Food" to "Restaurants, cafes, street food, food reviews",
    "Travel" to "Destinations, itineraries, hotels, travel tips",
    "Fitness" to "Workouts, exercise form, running, yoga",
    "Health" to "Medical information, nutrition, sleep, mental health",
    "Technology" to "Gadgets, apps, phones, computers, tech news",
    "Programming" to "Software development, code, developer tools",
    "AI" to "Artificial intelligence, language models, AI tools and research",
    "Science" to "Physics, biology, space, nature, experiments",
    "Business & Career" to "Startups, marketing, jobs, interviews, productivity at work",
    "Money & Investing" to "Personal finance, stocks, tax, savings",
    "News & Politics" to "Current events, government, world affairs",
    "Learning" to "Languages, study skills, courses, general education",
    "Books & Writing" to "Books, book reviews, literature, writing",
    "Music" to "Songs, music videos, concerts, instruments",
    "Movies & TV" to "Films, series, trailers, reviews, celebrities",
    "Comedy" to "Jokes, memes, sketches, stand-up",
    "Gaming" to "Video games, gameplay, game reviews",
    "Sports" to "Matches, highlights, athletes, teams",
    "Fashion & Beauty" to "Clothes, style, makeup, skin care, hair",
    "Home & Interior" to "Interior design, furniture, organization, gardens",
    "DIY & Crafts" to "Things to make or repair by hand, crafts, woodwork",
    "Art & Design" to "Drawing, illustration, graphic design, architecture",
    "Photography & Video" to "Camera technique, editing, film-making",
    "Cars & Vehicles" to "Cars, motorcycles, vehicle reviews",
    "Pets & Animals" to "Pets, animal care, wildlife",
    "Relationships & Family" to "Dating, marriage, parenting, friendship",
    "Motivation" to "Self-improvement, habits, spirituality, philosophy",
    "History & Culture" to "Historical events, traditions, society",
    "Shopping" to "Products to buy, deals, online stores",
    OTHER to "The link fits none of the other categories",
)

class Store private constructor(private val context: Context) :
    SQLiteOpenHelper(context, "interests.db", null, 2) {

    private val _items = MutableStateFlow(emptyList<Item>())
    val items: StateFlow<List<Item>> = _items

    private val _categories = MutableStateFlow(emptyMap<String, String?>())
    val categories: StateFlow<Map<String, String?>> = _categories

    init {
        refresh()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL UNIQUE,
                title TEXT, details TEXT, image TEXT, category TEXT, error TEXT
            )""",
        )
        db.execSQL("CREATE TABLE categories (name TEXT PRIMARY KEY COLLATE NOCASE, description TEXT)")
        STARTER_CATEGORIES.forEach { (name, description) ->
            db.execSQL("INSERT INTO categories VALUES (?, ?)", arrayOf(name, description))
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 2 has a new format for the details. A link without a title gets a new preview.
        db.execSQL("UPDATE items SET title = NULL WHERE category IS NULL")
    }

    /** Returns the new id, or null if the link is already saved. */
    fun add(url: String): Long? {
        val id = writableDatabase.insertWithOnConflict(
            "items", null, ContentValues().apply { put("url", url) }, SQLiteDatabase.CONFLICT_IGNORE,
        )
        refresh()
        return id.takeIf { it != -1L }
    }

    fun find(id: Long): Item? = queryItems("WHERE id = $id").firstOrNull()

    fun savePreview(id: Long, title: String?, details: String?, image: String?) =
        update(id, "title" to title, "details" to details, "image" to image)

    fun setError(id: Long, error: String?) = update(id, "error" to error)

    /** Saves the AI result, but keeps a category that you selected in the meantime. */
    fun setAiCategory(id: Long, category: String) =
        update(id, "category" to category, "error" to null, where = "id = ? AND category IS NULL")

    fun setCategory(id: Long, category: String) {
        writableDatabase.execSQL(
            "INSERT OR IGNORE INTO categories (name) VALUES (?)", arrayOf(category),
        )
        // Use the spelling that is already in the list, if there is one.
        writableDatabase.execSQL(
            "UPDATE items SET error = NULL, category = (SELECT name FROM categories WHERE name = ?) WHERE id = ?",
            arrayOf<Any>(category, id),
        )
        refresh()
    }

    fun delete(item: Item) {
        writableDatabase.delete("items", "id = ?", arrayOf(item.id.toString()))
        item.image?.let { File(it).delete() }
        refresh()
    }

    private fun update(id: Long, vararg values: Pair<String, String?>, where: String = "id = ?") {
        val row = ContentValues().apply { values.forEach { (key, value) -> put(key, value) } }
        writableDatabase.update("items", row, where, arrayOf(id.toString()))
        refresh()
    }

    @Synchronized
    private fun refresh() {
        _items.value = queryItems("ORDER BY id DESC")
        _categories.value = readableDatabase
            .rawQuery("SELECT name, description FROM categories ORDER BY name", null).use { rows ->
                buildMap { while (rows.moveToNext()) put(rows.getString(0), rows.getString(1)) }
            }
    }

    private fun queryItems(clause: String): List<Item> = readableDatabase
        .rawQuery("SELECT id, url, title, details, image, category, error FROM items $clause", null)
        .use { row ->
            buildList {
                while (row.moveToNext()) {
                    add(
                        Item(
                            row.getLong(0), row.getString(1), row.getString(2), row.getString(3),
                            row.getString(4), row.getString(5), row.getString(6),
                        ),
                    )
                }
            }
        }

    var apiKey: String
        get() = settings.getString("api_key", "").orEmpty()
        set(value) = settings.edit().putString("api_key", value).apply()

    private val settings get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    companion object {
        @Volatile private var instance: Store? = null

        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(context.applicationContext).also { instance = it }
        }
    }
}
