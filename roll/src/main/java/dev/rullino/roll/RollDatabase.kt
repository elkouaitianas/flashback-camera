package dev.rullino.roll

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** A roll (F-001): the film (preset) is a property of the roll. */
@Entity(tableName = "rolls")
data class RollEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val presetId: String,
    val style: RollStyle,
    val capacity: Int,
    val status: RollStatus = RollStatus.LOADED,
    val loadedAt: Long,
    val closedAt: Long? = null,
    val readyAt: Long? = null,
    val developedAt: Long? = null,
)

/** One exposed frame. The developed photo stays private until published to the gallery. */
@Entity(
    tableName = "frames",
    foreignKeys = [ForeignKey(entity = RollEntity::class, parentColumns = ["id"], childColumns = ["rollId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("rollId")],
)
data class FrameEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rollId: Long,
    val number: Int,
    val takenAt: Long,
    val presetId: String,
    val presetName: String,
    val flashFired: Boolean,
    /** Developed photo in app storage; null once published (the gallery copy is then the photo). */
    val privatePath: String?,
    /** Camera JPEG before the film effect (F-007), private. */
    val originalPath: String,
    /** Gallery photo: content URI (Android 10+) or file path (Android 8–9). */
    val galleryUri: String? = null,
    /** Human-readable place of the gallery photo. */
    val galleryLocation: String? = null,
    /** Prototype: viewfinder vs photo summary (metrics, flash) recorded at the shot. */
    val notes: String = "",
)

data class RollWithFrames(
    @Embedded val roll: RollEntity,
    @Relation(parentColumn = "id", entityColumn = "rollId") val frames: List<FrameEntity>,
)

class RollConverters {
    @TypeConverter fun styleToText(v: RollStyle) = v.name
    @TypeConverter fun textToStyle(v: String) = RollStyle.valueOf(v)
    @TypeConverter fun statusToText(v: RollStatus) = v.name
    @TypeConverter fun textToStatus(v: String) = RollStatus.valueOf(v)
}

@Dao
interface RollDao {
    @Transaction
    @Query("SELECT * FROM rolls ORDER BY loadedAt DESC")
    fun observeRolls(): Flow<List<RollWithFrames>>

    @Query("SELECT * FROM rolls WHERE status = 'LOADED' ORDER BY loadedAt DESC LIMIT 1")
    suspend fun loadedRoll(): RollEntity?

    @Query("SELECT * FROM rolls WHERE status = 'LOADED' ORDER BY loadedAt DESC LIMIT 1")
    fun observeLoadedRoll(): Flow<RollEntity?>

    @Query("SELECT * FROM rolls WHERE id = :id")
    suspend fun roll(id: Long): RollEntity?

    @Query("SELECT * FROM rolls WHERE status = 'LAB'")
    suspend fun rollsInLab(): List<RollEntity>

    @Query("SELECT * FROM frames WHERE rollId = :rollId ORDER BY number")
    suspend fun frames(rollId: Long): List<FrameEntity>

    @Query("SELECT COUNT(*) FROM frames WHERE rollId = :rollId")
    suspend fun frameCount(rollId: Long): Int

    @Query("SELECT COUNT(*) FROM frames WHERE rollId = :rollId")
    fun observeFrameCount(rollId: Long): Flow<Int>

    @Insert suspend fun insertRoll(roll: RollEntity): Long
    @Update suspend fun updateRoll(roll: RollEntity)
    @Insert suspend fun insertFrame(frame: FrameEntity): Long
    @Update suspend fun updateFrame(frame: FrameEntity)
}

@Database(entities = [RollEntity::class, FrameEntity::class], version = 1, exportSchema = false)
@TypeConverters(RollConverters::class)
abstract class RollDatabase : RoomDatabase() {
    abstract fun rolls(): RollDao

    companion object {
        @Volatile private var instance: RollDatabase? = null

        fun get(context: Context): RollDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RollDatabase::class.java, "rolls.db")
                .build().also { instance = it }
        }
    }
}
