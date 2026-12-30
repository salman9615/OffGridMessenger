package com.example.offgridmessenger.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import java.util.List;

/** Every query that takes a peerId matches the peer's unique ID exactly; names are never used to find a chat. */
@Dao
public interface MessageDao {
    @Insert
    long insertMessage(MessageEntity message);

    @Query("SELECT * FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId ORDER BY timestamp ASC")
    List<MessageEntity> getMessagesForPeer(String accountUser, String peerId);

    @Query("SELECT DISTINCT peerId FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId IS NOT NULL")
    List<String> getPeersWithMessages(String accountUser);

    @Query("SELECT * FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId ORDER BY timestamp DESC LIMIT 1")
    MessageEntity getLastMessageForPeer(String accountUser, String peerId);

    @Query("SELECT * FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isPendingSync = 1 ORDER BY timestamp ASC")
    List<MessageEntity> getPendingMessagesForPeer(String accountUser, String peerId);

    /** Returns all queued messages or sent messages that haven't received delivery or read ACK yet. */
    @Query("SELECT * FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND (isPendingSync = 1 OR (isSent = 1 AND status = 1)) ORDER BY timestamp ASC")
    List<MessageEntity> getUnacknowledgedMessagesForPeer(String accountUser, String peerId);

    /** The queued message has now gone out over the link: it becomes "sent" (never moves status backwards). */
    @Query("UPDATE messages SET isPendingSync = 0, status = CASE WHEN status < 1 THEN 1 ELSE status END WHERE id = :id")
    void markMessageSynced(long id);

    /**
     * The peer told us about one of OUR messages (delivered or read). Only messages we sent can change,
     * and the status only moves forward, so a late or repeated receipt can never lower it.
     */
    @Query("UPDATE messages SET status = :status, isPendingSync = 0 WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isSent = 1 AND msgId = :msgId AND status < :status")
    int raiseStatusByMsgId(String accountUser, String peerId, String msgId, int status);

    /** Messages from this peer that we have read but have not yet told the peer about. */
    @Query("SELECT * FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isSent = 0 AND isRead = 1 AND readReceiptSent = 0 AND msgId IS NOT NULL ORDER BY timestamp ASC")
    List<MessageEntity> getReadMessagesWithoutReceipt(String accountUser, String peerId);

    @Query("UPDATE messages SET readReceiptSent = 1 WHERE id = :id")
    void markReadReceiptSent(long id);

    /** Gives a message that was saved before IDs existed the ID it is about to be sent with. */
    @Query("UPDATE messages SET msgId = :msgId WHERE id = :id AND msgId IS NULL")
    void setMsgIdIfMissing(long id, String msgId);

    @Query("SELECT COUNT(*) FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isSent = 0 AND isRead = 0")
    int getUnreadCountForPeer(String accountUser, String peerId);

    @Query("UPDATE messages SET isRead = 1 WHERE LOWER(accountUser) = LOWER(:accountUser) AND (peerId = :peerId OR LOWER(peerName) = LOWER(:peerName)) AND isSent = 0 AND isRead = 0")
    void markMessagesAsReadByPeerOrName(String accountUser, String peerId, String peerName);

    @Query("UPDATE messages SET isRead = 1 WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isSent = 0 AND isRead = 0")
    void markMessagesAsRead(String accountUser, String peerId);

    @Query("DELETE FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId")
    void deleteConversation(String accountUser, String peerId);

    @Query("UPDATE messages SET reaction = :reaction WHERE id = :id")
    void updateReaction(long id, String reaction);

    @Query("DELETE FROM messages WHERE id = :id")
    void deleteMessageById(long id);

    /** True if this exact message from this peer is already stored (a repeat delivery). */
    @Query("SELECT COUNT(*) FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND msgId = :msgId")
    int countByMsgId(String accountUser, String peerId, String msgId);

    /** A peer asking to delete a message: only messages that peer sent can be removed. */
    @Query("DELETE FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND isSent = 0 AND msgId = :msgId")
    void deleteIncomingByMsgId(String accountUser, String peerId, String msgId);

    @Query("DELETE FROM messages WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND msgId = :msgId")
    void deleteByMsgId(String accountUser, String peerId, String msgId);

    @Query("UPDATE messages SET reaction = :reaction WHERE LOWER(accountUser) = LOWER(:accountUser) AND peerId = :peerId AND msgId = :msgId")
    void updateReactionByMsgId(String accountUser, String peerId, String msgId, String reaction);
}
