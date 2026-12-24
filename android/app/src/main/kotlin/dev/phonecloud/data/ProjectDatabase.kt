package dev.phonecloud.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAtMs DESC")
    fun listAll(): List<ProjectRecord>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    fun findById(id: String): ProjectRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(record: ProjectRecord)

    @Update
    fun update(record: ProjectRecord)

    @Query("DELETE FROM projects WHERE id = :id")
    fun deleteById(id: String)

    @Query("UPDATE projects SET lastRunAtMs = :lastRunAtMs, lastStatus = :status WHERE id = :id")
    fun updateRunStatus(id: String, lastRunAtMs: Long, status: String)
}

@Database(entities = [ProjectRecord::class], version = 1, exportSchema = true)
abstract class ProjectDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
}
