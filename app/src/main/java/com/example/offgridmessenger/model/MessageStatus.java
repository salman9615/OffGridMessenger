package com.example.offgridmessenger.model;

/**
 * Where one of OUR sent messages is on its way to the peer. Only ever moves forward.
 * <ul>
 *   <li>QUEUED    - peer was not connected, message waits on this phone (🕓)</li>
 *   <li>SENT      - handed to the live link to the peer (✓)</li>
 *   <li>DELIVERED - the peer's app confirmed it stored the message (✓✓)</li>
 *   <li>READ      - the peer opened the chat and saw it (✓✓ blue)</li>
 * </ul>
 */
public final class MessageStatus {
    public static final int QUEUED = 0;
    public static final int SENT = 1;
    public static final int DELIVERED = 2;
    public static final int READ = 3;

    private MessageStatus() {}

    public static String label(int status) {
        switch (status) {
            case SENT: return "Sent";
            case DELIVERED: return "Delivered";
            case READ: return "Read";
            default: return "Queued";
        }
    }

    public static String tick(int status) {
        switch (status) {
            case SENT: return "✓";
            case DELIVERED:
            case READ: return "✓✓";
            default: return "🕓";
        }
    }
}
