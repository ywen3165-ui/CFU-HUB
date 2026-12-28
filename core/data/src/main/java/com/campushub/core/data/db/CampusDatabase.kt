package com.campushub.core.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * 通用接口缓存表：课表、成绩、活动、账单等各服务数据先按 (serviceId + key) 缓存，
 * 离线时仍可读。各业务实体表在 M1 起逐步加入。
 */
@Entity(tableName = "service_cache")
data class ServiceCacheEntity(
    @PrimaryKey val cacheKey: String,
    val payload: String,
    val updatedAt: Long,
)

@Dao
interface ServiceCacheDao {
    @Query("SELECT * FROM service_cache WHERE cacheKey = :key")
    suspend fun get(key: String): ServiceCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: ServiceCacheEntity)

    @Query("DELETE FROM service_cache WHERE cacheKey LIKE :prefix || '%'")
    suspend fun clearByPrefix(prefix: String)
}

@Database(entities = [ServiceCacheEntity::class], version = 1, exportSchema = false)
abstract class CampusDatabase : RoomDatabase() {
    abstract fun serviceCacheDao(): ServiceCacheDao

    companion object {
        fun build(context: Context): CampusDatabase =
            Room.databaseBuilder(context.applicationContext, CampusDatabase::class.java, "campushub.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
