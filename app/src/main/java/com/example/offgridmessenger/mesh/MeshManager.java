package com.example.offgridmessenger.mesh;

import com.example.offgridmessenger.util.CryptoUtils;
import com.example.offgridmessenger.util.Identity;
import com.example.offgridmessenger.util.ImageCompressor;
import com.example.offgridmessenger.util.Session;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import androidx.annotation.NonNull;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.MessageEntity;
import com.example.offgridmessenger.model.MessageStatus;
import com.example.offgridmessenger.util.AvatarStore;
import com.example.offgridmessenger.util.NotificationHelper;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.*;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;

public class MeshManager {
    private static final String TAG = "MeshManager";

    /** Peers are always identified by peerId (their unique ID). peerName is only a label to show. */
    public interface MeshListener {
        void onPeerDiscovered(String endpointId, String peerId, String peerName);
        void onPeerConnected(String endpointId, String peerId, String peerName);
        void onPeerDisconnected(String endpointId);
        void onMessageReceived(String endpointId, String peerId, String peerName, String messageText);
        default void onConnectionRequested(String endpointId, String peerId, String peerName) {}
        default void onMeshError(String errorMsg) {}
        default void onPayloadProgress(String endpointId, long payloadId, int percent) {}
        default void onPeerTyping(String endpointId, String peerId, String peerName, boolean typing) {}
        /** A delivered or read receipt arrived: the status of one of our sent messages to this peer went up. */
        default void onMessageStatusChanged(String peerId) {}
        /** The peer's profile photo was received and saved (see AvatarStore). */
        default void onPeerProfileUpdated(String peerId) {}
    }

    private static final String SERVICE_ID = "com.example.offgridmessenger.SERVICE";
    private static final Strategy STRATEGY = Strategy.P2P_CLUSTER;

    private static MeshManager instance;
    private final Context context;
    private final ConnectionsClient connectionsClient;
    private final List<MeshListener> listeners = new CopyOnWriteArrayList<>();

    private String localUserName = "OffGridPeer";
    private String localUserId = "";
    private boolean isAdvertising = false;
    private boolean isDiscovering = false;
    // Keyed by Nearby endpoint ID. The PeerInfo holds the peer's unique ID and display name.
    private final Map<String, PeerInfo> connectedPeers = new HashMap<>();
    private final Map<String, PeerInfo> discoveredPeers = new HashMap<>();

    // Nearby BYTES payloads are limited to ~32 KB, so larger messages (photos, voice notes) are split into chunks.
    private static final int MAX_SINGLE_PAYLOAD_BYTES = 30000;
    private static final int CHUNK_CHARS = ChunkAssembler.CHUNK_CHARS;
    private static final int ENVELOPE_MARGIN_CHARS = 1000;
    private final ChunkAssembler chunks = new ChunkAssembler();
    private final SeenIds seenIds = new SeenIds(2000);
    private final Handler chunkCleaner = new Handler(Looper.getMainLooper());
    // Exponential backoff retry timers for advertising/discovery (4s, 8s, 16s, max 60s).
    private static final long MIN_RETRY_DELAY_MS = 4000L;
    private static final long MAX_RETRY_DELAY_MS = 60000L;
    private long advertisingRetryDelayMs = MIN_RETRY_DELAY_MS;
    private long discoveryRetryDelayMs = MIN_RETRY_DELAY_MS;
    private final Handler retryHandler = new Handler(Looper.getMainLooper());

    private static class PendingFileMeta {
        final String endpointId;
        final MeshPacket packet;
        final String senderName;
        PendingFileMeta(String endpointId, MeshPacket packet, String senderName) {
            this.endpointId = endpointId;
            this.packet = packet;
            this.senderName = senderName;
        }
    }
    private final Map<Long, PendingFileMeta> pendingFileMetas = new HashMap<>();
    private final Map<Long, Payload.File> incomingFiles = new HashMap<>();

    // Active in-flight ACK timeout & retry mechanism (5 seconds timeout, max 3 retries)
    private static final long ACK_TIMEOUT_MS = 5000L;
    private static final int MAX_ACK_RETRIES = 3;

    private static class InFlightMessage {
        final String peerId;
        final String msgId;
        final String mediaType;
        final String text;
        final String mediaData;
        final String replySenderId;
        final String replyText;
        long lastSentTimeMs;
        int retryCount;

        InFlightMessage(String peerId, String msgId, String mediaType, String text, String mediaData,
                        String replySenderId, String replyText, long lastSentTimeMs) {
            this.peerId = peerId;
            this.msgId = msgId;
            this.mediaType = mediaType;
            this.text = text;
            this.mediaData = mediaData;
            this.replySenderId = replySenderId;
            this.replyText = replyText;
            this.lastSentTimeMs = lastSentTimeMs;
            this.retryCount = 0;
        }
    }

    private final Map<String, InFlightMessage> inFlightMessages = new ConcurrentHashMap<>();
    private final Handler ackTimeoutHandler = new Handler(Looper.getMainLooper());
    private boolean isAckCheckerRunning = false;

    private final Runnable ackTimeoutChecker = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            List<String> toRemove = new ArrayList<>();
            for (Map.Entry<String, InFlightMessage> entry : inFlightMessages.entrySet()) {
                InFlightMessage item = entry.getValue();
                if (!isPeerConnected(item.peerId)) {
                    toRemove.add(entry.getKey());
                    continue;
                }
                if (now - item.lastSentTimeMs >= ACK_TIMEOUT_MS) {
                    if (item.retryCount < MAX_ACK_RETRIES) {
                        item.retryCount++;
                        item.lastSentTimeMs = now;
                        Log.d(TAG, "ACK timeout (5s) for msg " + item.msgId + " to peer " + item.peerId + ". Retrying (" + item.retryCount + "/" + MAX_ACK_RETRIES + ")...");
                        sendChatRaw(item.peerId, item.msgId, item.mediaType, item.text, item.mediaData, item.replySenderId, item.replyText);
                    } else {
                        Log.w(TAG, "Max ACK retries reached for msg " + item.msgId + ". Giving up active retry.");
                        toRemove.add(entry.getKey());
                    }
                }
            }
            for (String key : toRemove) {
                inFlightMessages.remove(key);
            }
            if (!inFlightMessages.isEmpty()) {
                ackTimeoutHandler.postDelayed(this, 2500L);
            } else {
                isAckCheckerRunning = false;
            }
        }
    };

    private void trackInFlightMessage(String peerId, String msgId, String mediaType, String text,
                                      String mediaData, String replySenderId, String replyText) {
        if (msgId == null || msgId.isEmpty()) return;
        inFlightMessages.put(msgId, new InFlightMessage(peerId, msgId, mediaType, text, mediaData,
                replySenderId, replyText, SystemClock.elapsedRealtime()));
        if (!isAckCheckerRunning) {
            isAckCheckerRunning = true;
            ackTimeoutHandler.postDelayed(ackTimeoutChecker, 2500L);
        }
    }

    private static boolean isAlready(Exception e, int statusCode) {
        return e instanceof ApiException
                && ((ApiException) e).getStatusCode() == statusCode;
    }

    public long getLastSeen(String peerId) {
        if (peerId == null || peerId.isEmpty()) return 0L;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_last_seen", Context.MODE_PRIVATE);
        return prefs.getLong(peerId, 0L);
    }

    private void touchLastSeen(String peerId) {
        if (peerId == null || peerId.isEmpty()) return;
        context.getSharedPreferences("offgrid_last_seen", Context.MODE_PRIVATE)
            .edit().putLong(peerId, System.currentTimeMillis()).apply();
    }

    public String getLocalUserId() {
        return localUserId.isEmpty() ? Identity.userId(context) : localUserId;
    }

    public static String newMessageId() {
        return UUID.randomUUID().toString();
    }

    /**
     * True if this photo or voice note still fits in one message once it is wrapped in the JSON
     * envelope. Checked on the real encoded size because JSON escapes some Base64 characters.
     */
    public static boolean mediaFits(String mediaData) {
        if (mediaData == null || mediaData.isEmpty()) return false;
        return MeshPacket.mediaBody(mediaData).toString().length() + ENVELOPE_MARGIN_CHARS <= ChunkAssembler.MAX_MESSAGE_CHARS;
    }

    // ---- sending ---------------------------------------------------------------------------

    /**
     * Sends a text, image or audio message to one peer over the live connection.
     * Returns false if that peer is not connected right now (the caller keeps it queued).
     *
     * @param msgId         the message's own unique ID; the same ID is stored on both devices
     * @param mediaType     "text", "image" or "audio"
     * @param text          the text (ignored for image and audio)
     * @param mediaData     Base64 data for image and audio
     * @param replySenderId ID of the author of the message being replied to, or null
     */
    public boolean sendChat(String peerId, String msgId, String mediaType, String text, String mediaData,
                            String replySenderId, String replyText) {
        boolean sent = sendChatRaw(peerId, msgId, mediaType, text, mediaData, replySenderId, replyText);
        if (sent) {
            trackInFlightMessage(peerId, msgId, mediaType, text, mediaData, replySenderId, replyText);
        }
        return sent;
    }

    private boolean sendChatRaw(String peerId, String msgId, String mediaType, String text, String mediaData,
                               String replySenderId, String replyText) {
        String type;
        JSONObject body;
        if (("image".equalsIgnoreCase(mediaType) || "audio".equalsIgnoreCase(mediaType)) && mediaData != null) {
            if ("image".equalsIgnoreCase(mediaType)) {
                mediaData = ImageCompressor.compressBase64Image(mediaData);
            }
            byte[] fileBytes;
            try {
                fileBytes = Base64.decode(stripLineBreaks(mediaData), Base64.DEFAULT);
            } catch (Exception e) {
                fileBytes = mediaData.getBytes(StandardCharsets.UTF_8);
            }
            if (fileBytes.length > MAX_SINGLE_PAYLOAD_BYTES) {
                String endpointId = getEndpointIdForPeer(peerId);
                if (endpointId != null) {
                    try {
                        boolean isImage = "image".equalsIgnoreCase(mediaType);
                        File tempFile = new File(context.getCacheDir(), "out_" + msgId + (isImage ? ".jpg" : ".m4a"));
                        FileOutputStream fos = new FileOutputStream(tempFile);
                        fos.write(fileBytes);
                        fos.close();

                        Payload filePayload = Payload.fromFile(tempFile);
                        String fileType = isImage ? MeshPacket.TYPE_IMAGE_FILE : MeshPacket.TYPE_AUDIO_FILE;
                        JSONObject fileBody = MeshPacket.mediaFileBody(filePayload.getId(), tempFile.getName(), tempFile.length());
                        if (sendPacket(peerId, fileType, msgId, fileBody)) {
                            connectionsClient.sendPayload(endpointId, filePayload);
                            return true;
                        }
                    } catch (Exception e) {
                        Log.e(TAG, "Error sending media file payload: " + e.getMessage(), e);
                    }
                }
            }
            type = "image".equalsIgnoreCase(mediaType) ? MeshPacket.TYPE_IMAGE : MeshPacket.TYPE_AUDIO;
            body = MeshPacket.mediaBody(stripLineBreaks(mediaData));
        } else {
            type = MeshPacket.TYPE_TEXT;
            body = MeshPacket.textBody(text != null ? text : "", replySenderId, replyText);
        }
        return sendPacket(peerId, type, msgId, body);
    }

    public boolean sendReaction(String peerId, String targetMsgId, String emoji) {
        if (!Ids.isUuid(targetMsgId) || emoji == null) return false;
        return sendPacket(peerId, MeshPacket.TYPE_REACT, newMessageId(), MeshPacket.reactBody(targetMsgId, emoji));
    }

    public boolean sendDelete(String peerId, String targetMsgId) {
        if (!Ids.isUuid(targetMsgId)) return false;
        return sendPacket(peerId, MeshPacket.TYPE_DELETE, newMessageId(), MeshPacket.deleteBody(targetMsgId));
    }

    /** Sends our profile photo to one connected peer. Returns false if there is no photo or no live link. */
    public boolean sendProfile(String peerId) {
        String photo = AvatarStore.ownBase64(context);
        if (photo == null) return false;
        return sendPacket(peerId, MeshPacket.TYPE_PROFILE, newMessageId(), MeshPacket.mediaBody(stripLineBreaks(photo)));
    }

    /** Sends our profile photo to everyone connected right now (used after the photo is changed). */
    public void sendProfileToAll() {
        for (PeerInfo p : new ArrayList<>(connectedPeers.values())) {
            sendProfile(p.id);
        }
    }

    /** Tells the sender their message reached us (delivered). Returns false if that peer is not connected. */
    private boolean sendDeliveredAck(String peerId, String targetMsgId) {
        if (!Ids.isUuid(targetMsgId)) return false;
        return sendPacket(peerId, MeshPacket.TYPE_ACK, newMessageId(), MeshPacket.receiptBody(targetMsgId));
    }

    /**
     * Tells a peer which of their messages we have read. Only messages that are already read here and
     * not yet reported are sent; one that cannot go out now (peer offline) is retried on the next
     * connection, so a read receipt is never lost and never sent twice.
     */
    public void sendReadReceipts(String peerId) {
        if (peerId == null || peerId.isEmpty() || peerId.startsWith("legacy:")) return;
        if (getEndpointIdForPeer(peerId) == null) return;
        try {
            AppDatabase db = AppDatabase.getInstance(context);
            List<MessageEntity> unreported = db.messageDao().getReadMessagesWithoutReceipt(getCurrentAccountUser(), peerId);
            for (MessageEntity msg : unreported) {
                if (!Ids.isUuid(msg.msgId)) continue;
                if (sendPacket(peerId, MeshPacket.TYPE_READ, newMessageId(), MeshPacket.receiptBody(msg.msgId))) {
                    db.messageDao().markReadReceiptSent(msg.id);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error sending read receipts: " + e.getMessage(), e);
        }
    }

    public void sendTyping(String peerId) {
        sendPacket(peerId, MeshPacket.TYPE_TYPING, newMessageId(), new JSONObject());
    }

    private static String stripLineBreaks(String base64) {
        return base64.indexOf('\n') < 0 && base64.indexOf('\r') < 0 ? base64 : base64.replace("\n", "").replace("\r", "");
    }

    /** One-to-one packet over the live link to a directly connected peer. */
    private boolean sendPacket(String peerId, String type, String id, JSONObject body) {
        String endpointId = getEndpointIdForPeer(peerId);
        if (endpointId == null) return false;
        String pubKey = CryptoUtils.getLocalPublicKeyBase64(context);
        MeshPacket packet = MeshPacket.create(id, type, localUserId, localUserName, peerId,
                MeshPacket.DIRECT_TTL, body);
        String sig = CryptoUtils.signData(context, packet.getSigData());
        packet = MeshPacket.createSigned(id, type, localUserId, localUserName, peerId,
                MeshPacket.DIRECT_TTL, body, sig, pubKey);
        seenIds.add(packet.id); // so an echo of our own packet is ignored
        sendWire(endpointId, packet.encode());
        return true;
    }

    /** Sends one wire string; splits it into CHK| chunks when it is too large for a single payload. */
    private void sendWire(String endpointId, String wire) {
        byte[] bytes = wire.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_SINGLE_PAYLOAD_BYTES) {
            connectionsClient.sendPayload(endpointId, Payload.fromBytes(bytes));
            return;
        }
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < wire.length()) {
            int end = Math.min(start + CHUNK_CHARS, wire.length());
            if (end < wire.length() && Character.isHighSurrogate(wire.charAt(end - 1))) end--;
            parts.add(wire.substring(start, end));
            start = end;
        }
        String id = Long.toString(System.nanoTime(), 36);
        for (int i = 0; i < parts.size(); i++) {
            String chunk = "CHK|" + id + "|" + i + "|" + parts.size() + "|" + parts.get(i);
            connectionsClient.sendPayload(endpointId, Payload.fromBytes(chunk.getBytes(StandardCharsets.UTF_8)));
        }
    }

    private String assembleChunk(String endpointId, String raw) {
        String message = chunks.add(endpointId, raw, SystemClock.elapsedRealtime());
        if (message == null) {
            // Frees a stalled transfer even if nothing else ever arrives.
            chunkCleaner.postDelayed(() -> chunks.purgeExpired(SystemClock.elapsedRealtime()),
                    ChunkAssembler.TIMEOUT_MS);
        }
        return message;
    }

    public static synchronized MeshManager getInstance(Context context) {
        if (instance == null) {
            instance = new MeshManager(context.getApplicationContext());
        }
        return instance;
    }

    private MeshManager(Context context) {
        this.context = context;
        this.connectionsClient = Nearby.getConnectionsClient(context);
    }

    public String getCurrentAccountUser() {
        SharedPreferences prefs = context.getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
        return Session.username(context, "default").toLowerCase().trim();
    }

    public void addListener(MeshListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(MeshListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void setListener(MeshListener listener) {
        listeners.clear();
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public boolean isMeshRunning() {
        return isAdvertising || isDiscovering;
    }

    /** A peer you have connected to before. Matched by unique ID, never by name. */
    public boolean isPairedPeer(String peerId) {
        if (peerId == null || peerId.isEmpty()) return false;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_paired_peers", Context.MODE_PRIVATE);
        return prefs.getBoolean("paired_" + peerId, false);
    }

    public void addPairedPeer(String peerId) {
        if (peerId == null || peerId.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_paired_peers", Context.MODE_PRIVATE);
        prefs.edit().putBoolean("paired_" + peerId, true).apply();
    }

    public void trackOutgoingRequest(String peerId) {
        if (peerId == null || peerId.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_pending_requests", Context.MODE_PRIVATE);
        prefs.edit().putBoolean("out_req_" + peerId, true).apply();
    }

    public boolean isPendingOutgoingRequest(String peerId) {
        if (peerId == null || peerId.isEmpty()) return false;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_pending_requests", Context.MODE_PRIVATE);
        return prefs.getBoolean("out_req_" + peerId, false);
    }

    public void saveIncomingConnectionRequest(String peerId, String peerName, String endpointId) {
        if (peerId == null || peerId.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_pending_requests", Context.MODE_PRIVATE);
        prefs.edit().putString("req_" + peerId, (peerName != null ? peerName : "Peer") + "|" + (endpointId != null ? endpointId : "")).apply();
    }

    public Map<String, PeerInfo> getPersistentPendingRequests() {
        Map<String, PeerInfo> map = new HashMap<>();
        SharedPreferences prefs = context.getSharedPreferences("offgrid_pending_requests", Context.MODE_PRIVATE);
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (entry.getKey().startsWith("req_") && entry.getValue() instanceof String) {
                String pId = entry.getKey().substring(4);
                String val = (String) entry.getValue();
                String[] parts = val.split("\\|", -1);
                String name = parts.length > 0 && !parts[0].isEmpty() ? parts[0] : "Peer";
                map.put(pId, new PeerInfo(pId, name));
            }
        }
        return map;
    }

    public void clearPendingRequest(String peerId) {
        if (peerId == null || peerId.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences("offgrid_pending_requests", Context.MODE_PRIVATE);
        prefs.edit().remove("req_" + peerId).remove("out_req_" + peerId).apply();
    }

    public synchronized void startMesh(String localUserName) {
        String userId = Identity.userId(context);
        if (isMeshRunning() && this.localUserName.equalsIgnoreCase(localUserName) && this.localUserId.equals(userId)) {
            Log.d(TAG, "Mesh is already running for user: " + localUserName);
            return;
        }
        this.localUserName = localUserName;
        this.localUserId = userId;
        advertisingRetryDelayMs = MIN_RETRY_DELAY_MS;
        discoveryRetryDelayMs = MIN_RETRY_DELAY_MS;
        stopMesh();
        startAdvertising();
        startDiscovery();
    }

    public synchronized void stopMesh() {
        try {
            if (isAdvertising) {
                connectionsClient.stopAdvertising();
                isAdvertising = false;
            }
            if (isDiscovering) {
                connectionsClient.stopDiscovery();
                isDiscovering = false;
            }
            connectionsClient.stopAllEndpoints();
        } catch (Exception e) {
            Log.e(TAG, "Error stopping mesh: " + e.getMessage(), e);
        }
        connectedPeers.clear();
        discoveredPeers.clear();
        advertisingRetryDelayMs = MIN_RETRY_DELAY_MS;
        discoveryRetryDelayMs = MIN_RETRY_DELAY_MS;
        retryHandler.removeCallbacksAndMessages(null);
        chunkCleaner.removeCallbacksAndMessages(null);
        chunks.clear(null);
    }

    /** What this device announces to others: its unique ID and its display name. */
    private String localEndpointName() {
        return new PeerInfo(localUserId, localUserName).toEndpointName();
    }

    private void startAdvertising() {
        AdvertisingOptions options = new AdvertisingOptions.Builder().setStrategy(STRATEGY).setLowPower(false).build();
        connectionsClient.startAdvertising(
            localEndpointName(),
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnSuccessListener(unused -> {
            isAdvertising = true;
            advertisingRetryDelayMs = MIN_RETRY_DELAY_MS;
            Log.d(TAG, "Advertising started successfully as " + localUserName + " (" + localUserId + ")");
        }).addOnFailureListener(e -> {
            if (isAlready(e, ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING)) {
                isAdvertising = true; // already running: nothing to retry
                return;
            }
            isAdvertising = false;
            long delay = advertisingRetryDelayMs;
            advertisingRetryDelayMs = Math.min(MAX_RETRY_DELAY_MS, advertisingRetryDelayMs * 2);
            Log.e(TAG, "Advertising failed: " + e.getMessage() + ". Retrying in " + (delay / 1000) + "s...", e);
            notifyError("Advertising starting...");
            retryHandler.postDelayed(() -> {
                if (!isAdvertising) {
                    startAdvertising();
                }
            }, delay);
        });
    }

    private void startDiscovery() {
        DiscoveryOptions options = new DiscoveryOptions.Builder().setStrategy(STRATEGY).setLowPower(false).build();
        connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnSuccessListener(unused -> {
            isDiscovering = true;
            discoveryRetryDelayMs = MIN_RETRY_DELAY_MS;
            Log.d(TAG, "Discovery started successfully");
        }).addOnFailureListener(e -> {
            if (isAlready(e, ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING)) {
                isDiscovering = true; // already running: nothing to retry
                return;
            }
            isDiscovering = false;
            long delay = discoveryRetryDelayMs;
            discoveryRetryDelayMs = Math.min(MAX_RETRY_DELAY_MS, discoveryRetryDelayMs * 2);
            Log.e(TAG, "Discovery failed: " + e.getMessage() + ". Retrying in " + (delay / 1000) + "s...", e);
            notifyError("Discovery starting...");
            retryHandler.postDelayed(() -> {
                if (!isDiscovering) {
                    startDiscovery();
                }
            }, delay);
        });
    }

    private void notifyError(String msg) {
        for (MeshListener l : listeners) {
            try { l.onMeshError(msg); } catch (Exception ignored) {}
        }
    }

    /** Connected peers by Nearby endpoint ID. */
    public Map<String, PeerInfo> getConnectedPeers() {
        return new HashMap<>(connectedPeers);
    }

    public Map<String, PeerInfo> getDiscoveredPeers() {
        return new HashMap<>(discoveredPeers);
    }

    /** True only if that exact peer (by unique ID) is connected right now. */
    public boolean isPeerConnected(String peerId) {
        return getEndpointIdForPeer(peerId) != null;
    }

    /** The live connection to that exact peer, or null. A name never selects a connection. */
    public String getEndpointIdForPeer(String peerId) {
        if (peerId == null || peerId.isEmpty()) return null;
        for (Map.Entry<String, PeerInfo> entry : connectedPeers.entrySet()) {
            if (entry.getValue().id.equals(peerId)) return entry.getKey();
        }
        return null;
    }

    public void connectToPeer(String endpointId) {
        Log.d(TAG, "Requesting connection to endpoint: " + endpointId);
        connectionsClient.requestConnection(localEndpointName(), endpointId, connectionLifecycleCallback)
            .addOnSuccessListener(unused -> Log.d(TAG, "Requested connection to " + endpointId))
            .addOnFailureListener(e -> Log.e(TAG, "Request connection failed for " + endpointId + ": " + e.getMessage()));
    }

    public void acceptConnection(String endpointId) {
        Log.d(TAG, "Accepting connection for endpoint: " + endpointId);
        connectionsClient.acceptConnection(endpointId, payloadCallback)
            .addOnSuccessListener(unused -> Log.d(TAG, "Successfully accepted connection from " + endpointId))
            .addOnFailureListener(e -> Log.e(TAG, "Accept connection failed for " + endpointId + ": " + e.getMessage()));
    }

    public void rejectConnection(String endpointId) {
        Log.d(TAG, "Rejecting connection for endpoint: " + endpointId);
        connectionsClient.rejectConnection(endpointId)
            .addOnSuccessListener(unused -> Log.d(TAG, "Rejected connection for " + endpointId))
            .addOnFailureListener(e -> Log.e(TAG, "Reject connection failed for " + endpointId + ": " + e.getMessage()));
    }

    /** Forwards a packet that is not for us (or is for everyone) to every other neighbour. */
    private void relayPacket(String excludeEndpointId, MeshPacket packet) {
        MeshPacket next = packet.nextHop();
        if (next == null || connectedPeers.size() <= 1) return;
        String wire = next.encode();
        for (String epId : connectedPeers.keySet()) {
            if (!epId.equals(excludeEndpointId)) {
                sendWire(epId, wire);
                Log.d(TAG, "Relayed mesh packet to endpoint: " + epId);
            }
        }
    }

    /** Sends everything queued for a peer while it was offline. */
    public void flushPendingMessagesForPeer(PeerInfo peer, String endpointId) {
        if (peer == null) return;
        try {
            AppDatabase db = AppDatabase.getInstance(context);
            List<MessageEntity> pendingList = db.messageDao().getUnacknowledgedMessagesForPeer(getCurrentAccountUser(), peer.id);
            for (MessageEntity msg : pendingList) {
                String msgId = msg.msgId;
                if (!Ids.isUuid(msgId)) {
                    msgId = newMessageId();
                    db.messageDao().setMsgIdIfMissing(msg.id, msgId);
                }
                // Chats are one-to-one, so a reply is either to our own message or to the peer's.
                String replySenderId = null;
                if (msg.replySender != null && msg.replyText != null) {
                    replySenderId = "You".equals(msg.replySender) ? localUserId : peer.id;
                }
                boolean sent = sendChat(peer.id, msgId, msg.mediaType, msg.messageText, msg.mediaUrl,
                        replySenderId, msg.replyText);
                if (sent) {
                    db.messageDao().markMessageSynced(msg.id);
                    Log.d(TAG, "Flushed pending offline message to " + peer.name);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error flushing pending messages: " + e.getMessage(), e);
        }
    }

    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            PeerInfo peer = PeerInfo.fromEndpointName(info.getEndpointName());
            if (peer == null || peer.id.equals(localUserId)) {
                Log.d(TAG, "Ignoring endpoint without a valid ID: " + endpointId);
                return;
            }
            Log.d(TAG, "Discovered endpoint: " + endpointId + " (" + peer.name + ", " + peer.shortId() + ")");
            discoveredPeers.put(endpointId, peer);

            for (MeshListener l : listeners) {
                try { l.onPeerDiscovered(endpointId, peer.id, peer.name); } catch (Exception ignored) {}
            }

            if (isPairedPeer(peer.id) && getEndpointIdForPeer(peer.id) == null) {
                Log.d(TAG, "Auto-connecting to previously paired friend: " + peer.name);
                connectToPeer(endpointId);
            }
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Endpoint lost: " + endpointId);
            discoveredPeers.remove(endpointId);
            if (!connectedPeers.containsKey(endpointId)) {
                for (MeshListener l : listeners) {
                    try { l.onPeerDisconnected(endpointId); } catch (Exception ignored) {}
                }
            }
        }
    };

    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo info) {
            PeerInfo peer = PeerInfo.fromEndpointName(info.getEndpointName());
            boolean isIncoming = info.isIncomingConnection();
            Log.d(TAG, "Connection initiated from " + endpointId + ", isIncoming=" + isIncoming);

            // No valid ID, our own ID, or an ID that already has a live connection: refuse.
            String existing = peer == null ? null : getEndpointIdForPeer(peer.id);
            if (peer == null || peer.id.equals(localUserId) || (existing != null && !existing.equals(endpointId))) {
                Log.w(TAG, "Rejecting connection from " + endpointId + ": missing, own or duplicate peer ID");
                rejectConnection(endpointId);
                return;
            }
            discoveredPeers.put(endpointId, peer);

            if (!isIncoming) {
                Log.d(TAG, "Auto-accepting outgoing request on initiator side: " + endpointId);
                acceptConnection(endpointId);
            } else if (isPairedPeer(peer.id) || isPendingOutgoingRequest(peer.id)) {
                Log.d(TAG, "Auto-accepting connection from paired friend or mutual requester: " + peer.name);
                acceptConnection(endpointId);
            } else {
                saveIncomingConnectionRequest(peer.id, peer.name, endpointId);
                for (MeshListener l : listeners) {
                    try { l.onConnectionRequested(endpointId, peer.id, peer.name); } catch (Exception ignored) {}
                }
            }
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            if (result.getStatus().isSuccess()) {
                PeerInfo peer = discoveredPeers.get(endpointId);
                if (peer == null) {
                    connectionsClient.disconnectFromEndpoint(endpointId);
                    return;
                }
                connectedPeers.put(endpointId, peer);
                addPairedPeer(peer.id);
                clearPendingRequest(peer.id);
                Log.d(TAG, "Successfully connected & paired to " + endpointId + " (" + peer.name + ", " + peer.shortId() + ")");

                flushPendingMessagesForPeer(peer, endpointId);
                sendReadReceipts(peer.id); // anything we read while this peer was away
                sendProfile(peer.id); // our photo goes over the same link as chat messages

                for (MeshListener l : listeners) {
                    try { l.onPeerConnected(endpointId, peer.id, peer.name); } catch (Exception ignored) {}
                }
            } else {
                Log.e(TAG, "Connection failed for " + endpointId + ": " + result.getStatus().getStatusMessage());
                connectedPeers.remove(endpointId);
                for (MeshListener l : listeners) {
                    try { l.onPeerDisconnected(endpointId); } catch (Exception ignored) {}
                }
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            Log.d(TAG, "Disconnected from " + endpointId);
            PeerInfo peer = connectedPeers.remove(endpointId);
            if (peer != null) touchLastSeen(peer.id);
            chunks.clear(endpointId);
            for (MeshListener l : listeners) {
                try { l.onPeerDisconnected(endpointId); } catch (Exception ignored) {}
            }
        }
    };

    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.FILE) {
                incomingFiles.put(payload.getId(), payload.asFile());
                checkCompleteFilePayload(endpointId, payload.getId());
                return;
            }
            if (payload.getType() != Payload.Type.BYTES || payload.asBytes() == null) return;
            String raw = new String(payload.asBytes(), StandardCharsets.UTF_8);
            if (raw.startsWith("CHK|")) {
                raw = assembleChunk(endpointId, raw);
                if (raw == null) return;
            }

            PeerInfo link = connectedPeers.get(endpointId);
            MeshPacket packet = MeshPacket.parse(raw);
            if (link == null || packet == null) {
                Log.w(TAG, "Dropped a payload that is not a valid packet");
                return;
            }

            if (packet.pubKey != null && !packet.pubKey.isEmpty()) {
                CryptoUtils.savePeerPublicKey(context, packet.senderId, packet.pubKey);
            }
            String storedKey = CryptoUtils.getPeerPublicKey(context, packet.senderId);
            if (storedKey != null && !storedKey.isEmpty() && packet.sig != null && !packet.sig.isEmpty()) {
                if (!CryptoUtils.verifySignature(packet.getSigData(), packet.sig, storedKey)) {
                    Log.w(TAG, "Signature verification failed for sender " + packet.senderId + ". Dropping packet.");
                    return;
                }
            }

            if (packet.senderId.equals(localUserId)) return;
            boolean forMe = packet.recipientId == null || packet.recipientId.equals(localUserId);
            if (!seenIds.add(packet.id)) {
                if (forMe && (MeshPacket.TYPE_TEXT.equals(packet.type) || MeshPacket.TYPE_IMAGE.equals(packet.type)
                        || MeshPacket.TYPE_AUDIO.equals(packet.type) || MeshPacket.TYPE_IMAGE_FILE.equals(packet.type)
                        || MeshPacket.TYPE_AUDIO_FILE.equals(packet.type))) {
                    sendDeliveredAck(packet.senderId, packet.id);
                }
                return;
            }

            // If the sender is the device we are directly connected to, trust the name it announced
            // when connecting; otherwise the packet came from further along the mesh.
            String senderName = packet.senderId.equals(link.id) ? link.name : packet.senderName;

            if (forMe) {
                deliver(endpointId, packet, senderName);
            }
            // Everything that is not addressed only to us keeps travelling (until its hops run out).
            if (!localUserId.equals(packet.recipientId)) {
                relayPacket(endpointId, packet);
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            long total = update.getTotalBytes();
            long transferred = update.getBytesTransferred();
            int status = update.getStatus();

            if (status == PayloadTransferUpdate.Status.IN_PROGRESS && total > 0) {
                int percent = (int) ((transferred * 100) / total);
                for (MeshListener l : listeners) {
                    try { l.onPayloadProgress(endpointId, update.getPayloadId(), percent); } catch (Exception ignored) {}
                }
            } else if (status == PayloadTransferUpdate.Status.SUCCESS) {
                checkCompleteFilePayload(endpointId, update.getPayloadId());
                for (MeshListener l : listeners) {
                    try { l.onPayloadProgress(endpointId, update.getPayloadId(), 100); } catch (Exception ignored) {}
                }
            }
        }
    };

    private synchronized void checkCompleteFilePayload(String endpointId, long payloadId) {
        PendingFileMeta meta = pendingFileMetas.get(payloadId);
        Payload.File file = incomingFiles.get(payloadId);
        if (meta != null && file != null && file.asJavaFile() != null && file.asJavaFile().exists()) {
            pendingFileMetas.remove(payloadId);
            incomingFiles.remove(payloadId);
            try {
                File javaFile = file.asJavaFile();
                byte[] bytes = new byte[(int) javaFile.length()];
                FileInputStream fis = new FileInputStream(javaFile);
                int readBytes = fis.read(bytes);
                fis.close();
                String base64 = Base64.encodeToString(bytes, Base64.NO_WRAP);
                boolean isImage = MeshPacket.TYPE_IMAGE_FILE.equals(meta.packet.type);
                String mediaType = isImage ? "image" : "audio";
                String msgText = isImage ? "📷 Photo" : "🎙️ Voice Note";

                AppDatabase db = AppDatabase.getInstance(context);
                String currentAccount = getCurrentAccountUser();
                if (db.messageDao().countByMsgId(currentAccount, meta.packet.senderId, meta.packet.id) == 0) {
                    db.messageDao().insertMessage(
                        new MessageEntity(currentAccount, meta.senderName, msgText, false, System.currentTimeMillis(),
                                false, false, base64, mediaType, null, null, null).withIds(meta.packet.senderId, meta.packet.id)
                    );
                }
                sendDeliveredAck(meta.packet.senderId, meta.packet.id);
                NotificationHelper.showNotification(context, meta.packet.senderId, meta.senderName, msgText);
                notifyMessage(endpointId, meta.packet.senderId, meta.senderName, msgText);
            } catch (Exception e) {
                Log.e(TAG, "Error saving file payload: " + e.getMessage(), e);
            }
        }
    }

    /** Acts on a valid packet addressed to this device. The chat is always the sender's unique ID. */
    private void deliver(String endpointId, MeshPacket packet, String senderName) {
        String peerId = packet.senderId;
        String currentAccount = getCurrentAccountUser();
        touchLastSeen(peerId);

        switch (packet.type) {
            case MeshPacket.TYPE_IMAGE_FILE:
            case MeshPacket.TYPE_AUDIO_FILE: {
                long payloadId = packet.body.optLong("payloadId", -1);
                if (payloadId != -1) {
                    pendingFileMetas.put(payloadId, new PendingFileMeta(endpointId, packet, senderName));
                    checkCompleteFilePayload(endpointId, payloadId);
                }
                return;
            }

            case MeshPacket.TYPE_TYPING:
                for (MeshListener l : listeners) {
                    try { l.onPeerTyping(endpointId, peerId, senderName, true); } catch (Exception ignored) {}
                }
                return;

            case MeshPacket.TYPE_PROFILE: {
                // A photo is only accepted from the device we are directly connected to, for that device's own ID.
                PeerInfo link = connectedPeers.get(endpointId);
                if (link == null || !link.id.equals(peerId)) return;
                try {
                    byte[] photo = Base64.decode(MeshPacket.string(packet.body, "data"), Base64.DEFAULT);
                    if (AvatarStore.save(context, peerId, photo)) {
                        for (MeshListener l : listeners) {
                            try { l.onPeerProfileUpdated(peerId); } catch (Exception ignored) {}
                        }
                    }
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "Ignored a profile photo that is not valid Base64");
                }
                return;
            }

            case MeshPacket.TYPE_ACK:
            case MeshPacket.TYPE_READ: {
                // The peer reports on a message WE sent to them. Delivered = their app saved it, read = they saw it.
                int status = MeshPacket.TYPE_READ.equals(packet.type) ? MessageStatus.READ : MessageStatus.DELIVERED;
                String targetMsgId = MeshPacket.string(packet.body, "target");
                if (targetMsgId != null) {
                    inFlightMessages.remove(targetMsgId);
                }
                try {
                    int changed = AppDatabase.getInstance(context).messageDao()
                        .raiseStatusByMsgId(currentAccount, peerId, targetMsgId, status);
                    if (changed > 0) {
                        for (MeshListener l : listeners) {
                            try { l.onMessageStatusChanged(peerId); } catch (Exception ignored) {}
                        }
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error saving message status: " + e.getMessage(), e);
                }
                return;
            }

            case MeshPacket.TYPE_DELETE:
                try {
                    // Only messages that this peer sent can be removed by this peer.
                    AppDatabase.getInstance(context).messageDao()
                        .deleteIncomingByMsgId(currentAccount, peerId, MeshPacket.string(packet.body, "target"));
                } catch (Exception e) {
                    Log.e(TAG, "Error deleting message: " + e.getMessage(), e);
                }
                notifyMessage(endpointId, peerId, senderName, "Delete");
                return;

            case MeshPacket.TYPE_REACT:
                try {
                    AppDatabase.getInstance(context).messageDao().updateReactionByMsgId(currentAccount, peerId,
                        MeshPacket.string(packet.body, "target"), MeshPacket.string(packet.body, "emoji"));
                } catch (Exception e) {
                    Log.e(TAG, "Error saving reaction: " + e.getMessage(), e);
                }
                notifyMessage(endpointId, peerId, senderName, "Reaction");
                return;

            default:
                break; // text, image, audio: stored below
        }

        String msgText;
        String mediaType = "text";
        String mediaUrl = null;
        String replySender = null;
        String replyText = null;

        if (MeshPacket.TYPE_IMAGE.equals(packet.type)) {
            mediaType = "image";
            mediaUrl = MeshPacket.string(packet.body, "data");
            msgText = "📷 Photo";
        } else if (MeshPacket.TYPE_AUDIO.equals(packet.type)) {
            mediaType = "audio";
            mediaUrl = MeshPacket.string(packet.body, "data");
            msgText = "🎙️ Voice Note";
        } else {
            msgText = MeshPacket.string(packet.body, "text");
            JSONObject reply = packet.body.optJSONObject("reply");
            if (reply != null) {
                // The reply names the author by ID, so "You" means us and not whoever the sender called "You".
                replySender = localUserId.equals(MeshPacket.string(reply, "senderId")) ? "You" : senderName;
                replyText = MeshPacket.string(reply, "text");
            }
        }

        try {
            AppDatabase db = AppDatabase.getInstance(context);
            if (db.messageDao().countByMsgId(currentAccount, peerId, packet.id) > 0) {
                sendDeliveredAck(peerId, packet.id); // the sender may have missed our first ack
                return; // the same message arrived again
            }
            db.messageDao().insertMessage(
                new MessageEntity(currentAccount, senderName, msgText, false, System.currentTimeMillis(), false, false,
                        mediaUrl, mediaType, null, replySender, replyText).withIds(peerId, packet.id)
            );
            Log.d(TAG, "Saved incoming " + mediaType + " message from " + peerId);
            sendDeliveredAck(peerId, packet.id); // only after it is really saved
        } catch (Exception e) {
            Log.e(TAG, "Error saving incoming payload to DB: " + e.getMessage(), e);
        }

        NotificationHelper.showNotification(context, peerId, senderName, msgText);
        notifyMessage(endpointId, peerId, senderName, msgText);
    }

    private void notifyMessage(String endpointId, String peerId, String peerName, String text) {
        for (MeshListener l : listeners) {
            try { l.onMessageReceived(endpointId, peerId, peerName, text); } catch (Exception ignored) {}
        }
    }
}
