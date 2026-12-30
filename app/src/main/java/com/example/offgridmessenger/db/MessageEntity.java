package com.example.offgridmessenger.db;

import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "messages",
    indices = {
        @Index(value = {"accountUser", "peerId", "msgId"}),
        @Index(value = {"accountUser", "peerId", "timestamp"}),
        @Index(value = {"accountUser", "peerId", "status"})
    }
)
public class MessageEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String accountUser;
    /** Display label only. It can change and two people can share it; use peerId to identify the peer. */
    public String peerName;
    public String messageText;
    public boolean isSent;
    public long timestamp;
    public boolean isPendingSync;
    public boolean isRead;

    public String mediaUrl;
    public String mediaType; // "text", "image", "audio"
    public String reaction;  // "❤️", "👍", "😂", etc.
    public String replySender;
    public String replyText;

    /** The peer's permanent unique ID. Conversations are grouped by this, never by name. */
    public String peerId;
    /** Unique ID of this message (same as the packet ID on the wire); reactions and deletes point to it. */
    public String msgId;

    /** Delivery state of a message WE sent: see MessageStatus (0 queued, 1 sent, 2 delivered, 3 read). */
    @ColumnInfo(defaultValue = "0")
    public int status;
    /** For a message we received: true once we told the sender that we read it. */
    @ColumnInfo(defaultValue = "0")
    public boolean readReceiptSent;

    public MessageEntity(String accountUser, String peerName, String messageText, boolean isSent, long timestamp, boolean isPendingSync, boolean isRead, String mediaUrl, String mediaType, String reaction, String replySender, String replyText) {
        this.accountUser = accountUser != null ? accountUser.toLowerCase().trim() : "default";
        this.peerName = peerName;
        this.messageText = messageText;
        this.isSent = isSent;
        this.timestamp = timestamp;
        this.isPendingSync = isPendingSync;
        this.isRead = isRead;
        this.mediaUrl = mediaUrl;
        this.mediaType = mediaType != null ? mediaType : "text";
        this.reaction = reaction;
        this.replySender = replySender;
        this.replyText = replyText;
        // A message we sent starts as queued, or as sent if it already went out over the link.
        this.status = isSent ? (isPendingSync ? 0 : 1) : 0;
    }

    public MessageEntity withIds(String peerId, String msgId) {
        this.peerId = peerId;
        this.msgId = msgId;
        return this;
    }

    @Ignore
    public MessageEntity(String accountUser, String peerName, String messageText, boolean isSent, long timestamp, boolean isPendingSync, boolean isRead) {
        this(accountUser, peerName, messageText, isSent, timestamp, isPendingSync, isRead, null, "text", null, null, null);
    }

    @Ignore
    public MessageEntity(String accountUser, String peerName, String messageText, boolean isSent, long timestamp, boolean isPendingSync) {
        this(accountUser, peerName, messageText, isSent, timestamp, isPendingSync, false, null, "text", null, null, null);
    }
}
