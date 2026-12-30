package com.example.offgridmessenger.model;

public class Conversation {
    /** The peer's unique ID. This identifies the chat; name is only the label shown. */
    public final String peerId;
    public final String name;
    public final String message;
    public final String time;
    public final int unreadCount;
    public final long timestamp;
    public final boolean pinned;

    public Conversation(String name, String message, String time) {
        this(name, message, time, 0);
    }

    public Conversation(String name, String message, String time, int unreadCount) {
        this(name, message, time, unreadCount, 0L, false);
    }

    public Conversation(String name, String message, String time, int unreadCount, long timestamp, boolean pinned) {
        this(name, name, message, time, unreadCount, timestamp, pinned);
    }

    public Conversation(String peerId, String name, String message, String time, int unreadCount, long timestamp, boolean pinned) {
        this.peerId = peerId;
        this.name = name;
        this.message = message;
        this.time = time;
        this.unreadCount = unreadCount;
        this.timestamp = timestamp;
        this.pinned = pinned;
    }
}
