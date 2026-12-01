package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.core.security.KeystoreManager
import com.example.core.security.RedactedLogger
import com.example.data.local.dao.CallRecordDao
import com.example.data.local.dao.ContactDao
import com.example.data.local.dao.ConversationDao
import com.example.data.local.dao.GroupParticipantDao
import com.example.data.local.dao.MediaDao
import com.example.data.local.dao.MessageDao
import com.example.data.local.dao.ProfileDao
import com.example.data.local.entity.CallDirection
import com.example.data.local.entity.CallOutcome
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.CallType
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.DeliveryStatus
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.GroupRole
import com.example.data.local.entity.LocalProfileEntity
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.MessageType
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

class BoomTypeConverters {
    @TypeConverter fun fromMessageType(value: MessageType): String = value.name
    @TypeConverter fun toMessageType(value: String): MessageType =
        MessageType.entries.firstOrNull { it.name == value } ?: MessageType.TEXT

    @TypeConverter fun fromDeliveryStatus(value: DeliveryStatus): String = value.name
    @TypeConverter fun toDeliveryStatus(value: String): DeliveryStatus =
        DeliveryStatus.entries.firstOrNull { it.name == value } ?: DeliveryStatus.SENT

    @TypeConverter fun fromGroupRole(value: GroupRole): String = value.name
    @TypeConverter fun toGroupRole(value: String): GroupRole =
        GroupRole.entries.firstOrNull { it.name == value } ?: GroupRole.MEMBER

    @TypeConverter fun fromCallType(value: CallType): String = value.name
    @TypeConverter fun toCallType(value: String): CallType =
        CallType.entries.firstOrNull { it.name == value } ?: CallType.AUDIO

    @TypeConverter fun fromCallDirection(value: CallDirection): String = value.name
    @TypeConverter fun toCallDirection(value: String): CallDirection =
        CallDirection.entries.firstOrNull { it.name == value } ?: CallDirection.OUTGOING

    @TypeConverter fun fromCallOutcome(value: CallOutcome): String = value.name
    @TypeConverter fun toCallOutcome(value: String): CallOutcome =
        CallOutcome.entries.firstOrNull { it.name == value } ?: CallOutcome.CONNECTED
}

@Database(
    entities = [
        LocalProfileEntity::class,
        ContactEntity::class,
        ConversationEntity::class,
        GroupParticipantEntity::class,
        MessageEntity::class,
        CallRecordEntity::class,
        MediaItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(BoomTypeConverters::class)
abstract class BoomDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun contactDao(): ContactDao
    abstract fun conversationDao(): ConversationDao
    abstract fun groupParticipantDao(): GroupParticipantDao
    abstract fun messageDao(): MessageDao
    abstract fun callRecordDao(): CallRecordDao
    abstract fun mediaDao(): MediaDao

    fun runIntegrityCheck(): Boolean {
        return try {
            openHelper.writableDatabase.query("PRAGMA quick_check").use { cursor ->
                cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
            }
        } catch (e: Exception) {
            RedactedLogger.e("SQLCipherDB", "Integrity check failed", e)
            false
        }
    }

    companion object {
        const val DATABASE_NAME = "boom_encrypted_vault.db"

        @Volatile
        private var INSTANCE: BoomDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved for future schema upgrades while preserving encrypted records
            }
        }

        fun getInstance(context: Context): BoomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildEncryptedDatabase(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }

        private fun buildEncryptedDatabase(context: Context): BoomDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = KeystoreManager.getOrCreateSqlCipherPassphrase(context)
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(context, BoomDatabase::class.java, DATABASE_NAME)
                .openHelperFactory(factory)
                .addMigrations(MIGRATION_1_2)
                .build()
        }

        suspend fun wipeAllLocalTables(db: BoomDatabase) {
            db.messageDao().clearAll()
            db.mediaDao().clearAll()
            db.groupParticipantDao().clearAll()
            db.conversationDao().clearAll()
            db.callRecordDao().clearAll()
            db.contactDao().clearAll()
            db.profileDao().clearProfile()
        }
    }
}
