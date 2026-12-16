package com.example.profiles.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.profiles.domain.BuiltIn
import com.example.profiles.domain.FieldType
import java.time.LocalDate

class Converters {
    @TypeConverter fun dateToString(date: LocalDate): String = date.toString()
    @TypeConverter fun stringToDate(value: String): LocalDate = LocalDate.parse(value)
}

@Database(
    entities = [
        GroupEntity::class, FieldDefEntity::class, PersonEntity::class, FieldValueEntity::class,
        HistoryEntity::class, ReminderEntity::class, PendingChangeEntity::class, ServerProfileEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDb : RoomDatabase() {
    abstract fun profilesDao(): ProfilesDao
    abstract fun historyDao(): HistoryDao
    abstract fun reminderDao(): ReminderDao
    abstract fun syncDao(): SyncDao

    companion object {
        fun create(context: Context, name: String): AppDb =
            Room.databaseBuilder(context.applicationContext, AppDb::class.java, name)
                .addCallback(Seed)
                .build()
    }

    private object Seed : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT INTO person_groups (id, name, isDefault) VALUES (?, ?, 1)",
                arrayOf<Any>(BuiltIn.NO_GROUP_ID, "No group")
            )
            val fields = listOf(
                arrayOf<Any?>(BuiltIn.FAVORITE_COLOR_ID, "Favorite color", FieldType.TEXT.name, BuiltIn.KEY_FAVORITE_COLOR, 1, 0),
                arrayOf<Any?>(BuiltIn.WISHLIST_ID, "Wishlist", FieldType.TEXT.name, BuiltIn.KEY_WISHLIST, 1, 1),
                arrayOf<Any?>(BuiltIn.FACTS_ID, "Facts", FieldType.TEXT.name, BuiltIn.KEY_FACTS, 0, 2)
            )
            fields.forEach {
                db.execSQL(
                    "INSERT INTO field_defs (id, name, type, builtInKey, deletable, position) VALUES (?, ?, ?, ?, ?, ?)",
                    it
                )
            }
        }
    }
}
