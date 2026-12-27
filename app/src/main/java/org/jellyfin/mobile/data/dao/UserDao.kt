package org.jellyfin.mobile.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import org.jellyfin.mobile.data.entity.UserEntity
import org.jellyfin.mobile.data.entity.UserEntity.Key.ID
import org.jellyfin.mobile.data.entity.UserEntity.Key.SERVER_ID
import org.jellyfin.mobile.data.entity.UserEntity.Key.TABLE_NAME
import org.jellyfin.mobile.data.entity.UserEntity.Key.USER_ID
import java.util.UUID

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insert(entity: UserEntity): Long

    fun insert(serverId: Long, userId: UUID, accessToken: String?) = insert(UserEntity(serverId, userId, accessToken))

    @Transaction
    fun upsert(serverId: Long, userId: UUID, accessToken: String?): Long {
        return when (val user = getByUserId(serverId, userId)) {
            null -> insert(serverId, userId, accessToken)
            else -> {
                update(user.id, accessToken)
                user.id
            }
        }
    }

    @Query("SELECT * FROM $TABLE_NAME WHERE $SERVER_ID = :serverId AND $USER_ID = :userId")
    fun getByUserId(serverId: Long, userId: UUID): UserEntity?

    @Query("UPDATE $TABLE_NAME SET access_token = :accessToken WHERE $ID = :id")
    fun update(id: Long, accessToken: String?): Int
}
