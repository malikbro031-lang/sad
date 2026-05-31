package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "custom_cards")
data class CustomCard(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val titleUrdu: String,
    val titleEnglish: String,
    val speechUrdu: String,
    val speechEnglish: String,
    val emoji: String,
    val category: String,
    val usageCount: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@Dao
interface CustomCardDao {
    @Query("SELECT * FROM custom_cards ORDER BY usageCount DESC, timestamp DESC")
    fun getAllCards(): Flow<List<CustomCard>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCard(card: CustomCard)

    @Update
    suspend fun updateCard(card: CustomCard)

    @Delete
    suspend fun deleteCard(card: CustomCard)

    @Query("UPDATE custom_cards SET usageCount = usageCount + 1 WHERE id = :cardId")
    suspend fun incrementUsage(cardId: Int)
}

@Database(entities = [CustomCard::class], version = 1, exportSchema = false)
abstract class CardDatabase : RoomDatabase() {
    abstract fun customCardDao(): CustomCardDao

    companion object {
        @Volatile
        private var INSTANCE: CardDatabase? = null

        fun getDatabase(context: Context): CardDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CardDatabase::class.java,
                    "aac_card_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
