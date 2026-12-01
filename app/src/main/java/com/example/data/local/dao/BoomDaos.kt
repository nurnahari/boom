package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.DeliveryStatus
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.GroupRole
import com.example.data.local.entity.LocalProfileEntity
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM local_profile LIMIT 1")
    fun observeProfile(): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profile LIMIT 1")
    suspend fun getProfileOnce(): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)

    @Query("DELETE FROM local_profile")
    suspend fun clearProfile()
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts WHERE isBlocked = 0 ORDER BY isRegisteredOnBoom DESC, displayName ASC")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE isBlocked = 1 ORDER BY displayName ASC")
    fun observeBlockedContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts")
    suspend fun getAllContactsOnce(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE contactId = :contactId LIMIT 1")
    suspend fun getContactById(contactId: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE boomUserId = :boomUserId OR phoneNumber = :phoneNumber LIMIT 1")
    suspend fun findContactByUserOrPhone(boomUserId: String?, phoneNumber: String?): ContactEntity?

    @Query("SELECT * FROM contacts WHERE isBlocked = 0 AND (displayName LIKE '%' || :query || '%' OR phoneNumber LIKE '%' || :query || '%') ORDER BY displayName ASC")
    fun searchContacts(query: String): Flow<List<ContactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContacts(contacts: List<ContactEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: ContactEntity)

    @Query("UPDATE contacts SET isBlocked = :blocked, updatedAt = :updatedAt WHERE contactId = :contactId")
    suspend fun setBlocked(contactId: String, blocked: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM contacts")
    suspend fun clearAll()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE isArchived = 0 ORDER BY isPinned DESC, lastMessageAt DESC")
    fun observeActiveConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE isArchived = 1 ORDER BY lastMessageAt DESC")
    fun observeArchivedConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    fun observeConversation(conversationId: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE conversationId = :conversationId LIMIT 1")
    suspend fun getConversationOnce(conversationId: String): ConversationEntity?

    @Query("SELECT * FROM conversations")
    suspend fun getAllConversationsOnce(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE title LIKE '%' || :query || '%' OR lastMessagePreview LIKE '%' || :query || '%' ORDER BY lastMessageAt DESC")
    fun searchConversations(query: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE isGroup = 1 AND title LIKE '%' || :query || '%' ORDER BY lastMessageAt DESC")
    fun searchGroups(query: String): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversations(conversations: List<ConversationEntity>)

    @Query("UPDATE conversations SET isPinned = :pinned WHERE conversationId = :conversationId")
    suspend fun setPinned(conversationId: String, pinned: Boolean)

    @Query("UPDATE conversations SET isArchived = :archived WHERE conversationId = :conversationId")
    suspend fun setArchived(conversationId: String, archived: Boolean)

    @Query("UPDATE conversations SET isMuted = :muted, muteUntilAt = :until WHERE conversationId = :conversationId")
    suspend fun setMuted(conversationId: String, muted: Boolean, until: Long? = null)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE conversationId = :conversationId")
    suspend fun clearUnread(conversationId: String)

    @Query("UPDATE conversations SET isTyping = :typing WHERE conversationId = :conversationId")
    suspend fun setTyping(conversationId: String, typing: Boolean)

    @Query("DELETE FROM conversations WHERE conversationId = :conversationId")
    suspend fun deleteConversation(conversationId: String)

    @Query("DELETE FROM conversations")
    suspend fun clearAll()
}

@Dao
interface GroupParticipantDao {
    @Query("SELECT * FROM group_participants WHERE conversationId = :conversationId ORDER BY role ASC, displayName ASC")
    fun observeParticipants(conversationId: String): Flow<List<GroupParticipantEntity>>

    @Query("SELECT * FROM group_participants")
    suspend fun getAllParticipantsOnce(): List<GroupParticipantEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParticipants(participants: List<GroupParticipantEntity>)

    @Query("UPDATE group_participants SET role = :role WHERE conversationId = :conversationId AND userId = :userId")
    suspend fun updateRole(conversationId: String, userId: String, role: GroupRole)

    @Query("DELETE FROM group_participants WHERE conversationId = :conversationId AND userId = :userId")
    suspend fun removeParticipant(conversationId: String, userId: String)

    @Query("DELETE FROM group_participants")
    suspend fun clearAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE messageId = :messageId LIMIT 1")
    suspend fun getMessageOnce(messageId: String): MessageEntity?

    @Query("SELECT * FROM messages")
    suspend fun getAllMessagesOnce(): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE isDeleted = 0 AND body LIKE '%' || :query || '%' ORDER BY timestamp DESC LIMIT 100")
    fun searchMessages(query: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<MessageEntity>)

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("UPDATE messages SET deliveryStatus = :status WHERE messageId = :messageId")
    suspend fun updateDeliveryStatus(messageId: String, status: DeliveryStatus)

    @Query("UPDATE messages SET deliveryStatus = 'READ' WHERE conversationId = :conversationId AND senderId != :ownUid AND deliveryStatus != 'READ'")
    suspend fun markConversationMessagesRead(conversationId: String, ownUid: String)

    @Query("DELETE FROM messages WHERE messageId = :messageId")
    suspend fun deleteMessageHard(messageId: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteConversationMessages(conversationId: String)

    @Query("DELETE FROM messages")
    suspend fun clearAll()
}

@Dao
interface CallRecordDao {
    @Query("SELECT * FROM call_records ORDER BY timestamp DESC")
    fun observeCallHistory(): Flow<List<CallRecordEntity>>

    @Query("SELECT * FROM call_records")
    suspend fun getAllCallRecordsOnce(): List<CallRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallRecord(record: CallRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallRecords(records: List<CallRecordEntity>)

    @Query("DELETE FROM call_records WHERE callId = :callId")
    suspend fun deleteCallRecord(callId: String)

    @Query("DELETE FROM call_records")
    suspend fun clearAll()
}

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items ORDER BY createdAt DESC")
    fun observeAllMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE conversationId = :conversationId ORDER BY createdAt DESC")
    fun observeConversationMedia(conversationId: String): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE fileName LIKE '%' || :query || '%' ORDER BY createdAt DESC")
    fun searchMedia(query: String): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items")
    suspend fun getAllMediaOnce(): List<MediaItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedia(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaItems(items: List<MediaItemEntity>)

    @Query("DELETE FROM media_items WHERE mediaId = :mediaId")
    suspend fun deleteMediaRecord(mediaId: String)

    @Query("DELETE FROM media_items")
    suspend fun clearAll()
}
