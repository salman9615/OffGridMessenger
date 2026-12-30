package com.example.offgridmessenger.model;

public class ChatMessage {
    public long id;
    /** Unique message ID shared with the peer; null only for messages saved before IDs existed. */
    public String msgId;
    public final String text;
    public final boolean sent;
    public final String time;
    public final boolean pending;
    /** For a message we sent: see MessageStatus (queued, sent, delivered, read). Unused for received messages. */
    public int status;

    public String mediaUrl;
    public String mediaType; // "text", "image", "audio"
    public String reaction;
    public String replySender;
    public String replyText;
    public long timestamp = 0L;
    public int progressPercent = -1; // -1 or 100 = completed, 0-99 = in progress

    public ChatMessage(long id, String text, boolean sent, String time, boolean pending, String mediaUrl, String mediaType, String reaction, String replySender, String replyText) {
        this.id = id;
        this.text = text;
        this.sent = sent;
        this.time = time;
        this.pending = pending;
        this.mediaUrl = mediaUrl;
        this.mediaType = mediaType != null ? mediaType : "text";
        this.reaction = reaction;
        this.replySender = replySender;
        this.replyText = replyText;
        this.progressPercent = -1;
        this.status = sent ? (pending ? MessageStatus.QUEUED : MessageStatus.SENT) : MessageStatus.QUEUED;
    }

    public ChatMessage(String text, boolean sent, String time, boolean pending) {
        this(0, text, sent, time, pending, null, "text", null, null, null);
    }

    public ChatMessage(String text, boolean sent) {
        this(0, text, sent, "Now", false, null, "text", null, null, null);
    }
}
