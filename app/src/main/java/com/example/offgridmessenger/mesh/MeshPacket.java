package com.example.offgridmessenger.mesh;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One message on the wire, always a single JSON object:
 *
 * <pre>
 * {"v":1, "id":"&lt;uuid&gt;", "type":"text", "senderId":"&lt;uuid&gt;", "senderName":"Ali",
 *  "recipientId":"&lt;uuid&gt; or null", "ttl":1, "timestamp":1700000000000, "body":{...}}
 * </pre>
 *
 * The body depends on the type:
 * <ul>
 *   <li>text:   {"text":"...", "reply":{"senderId":"&lt;uuid&gt;","text":"..."}}  (reply is optional)</li>
 *   <li>image / audio: {"data":"&lt;base64&gt;"}</li>
 *   <li>react:  {"target":"&lt;message id&gt;","emoji":"..."}</li>
 *   <li>delete: {"target":"&lt;message id&gt;"}</li>
 *   <li>ack:    {"target":"&lt;message id&gt;"}  receiver to sender: "I stored your message" (delivered)</li>
 *   <li>read:   {"target":"&lt;message id&gt;"}  receiver to sender: "I opened the chat and saw it" (read)</li>
 *   <li>typing: {}</li>
 * </ul>
 *
 * Text is JSON string data, so it can hold any character, including ':' and '|'.
 * {@code senderId} is what identifies the sender; {@code senderName} is only for display.
 * Note that senderId is a claim, not proof: nothing here is signed yet.
 */
final class MeshPacket {
    static final int VERSION = 1;
    /** Hops a flooded (broadcast) packet may travel. */
    static final int MAX_TTL = 5;
    /** A one-to-one message to a directly connected peer is never forwarded. */
    static final int DIRECT_TTL = 1;
    static final int MAX_EMOJI_CHARS = 16;

    static final String TYPE_TEXT = "text";
    static final String TYPE_IMAGE = "image";
    static final String TYPE_AUDIO = "audio";
    static final String TYPE_IMAGE_FILE = "image_file";
    static final String TYPE_AUDIO_FILE = "audio_file";
    static final String TYPE_REACT = "react";
    static final String TYPE_DELETE = "delete";
    static final String TYPE_TYPING = "typing";
    /** Delivery receipt: the peer's app saved our message. Body: {"target":"<message id>"}. */
    static final String TYPE_ACK = "ack";
    /** Read receipt: the peer opened the chat and saw our message. Body: {"target":"<message id>"}. */
    static final String TYPE_READ = "read";
    /** A person's profile photo, sent once after connecting: {"data":"<base64 jpeg>"}. */
    static final String TYPE_PROFILE = "profile";
    static final int MAX_PROFILE_CHARS = 140_000;

    final String id;
    final String type;
    final String senderId;
    final String senderName;
    /** Null means "everyone". */
    final String recipientId;
    final int ttl;
    final long timestamp;
    final JSONObject body;
    final String sig;
    final String pubKey;

    MeshPacket(String id, String type, String senderId, String senderName, String recipientId,
               int ttl, long timestamp, JSONObject body, String sig, String pubKey) {
        this.id = id;
        this.type = type;
        this.senderId = senderId;
        this.senderName = senderName;
        this.recipientId = recipientId;
        this.ttl = ttl;
        this.timestamp = timestamp;
        this.body = body;
        this.sig = sig;
        this.pubKey = pubKey;
    }

    private MeshPacket(String id, String type, String senderId, String senderName, String recipientId,
                       int ttl, long timestamp, JSONObject body) {
        this(id, type, senderId, senderName, recipientId, ttl, timestamp, body, null, null);
    }

    static MeshPacket create(String id, String type, String senderId, String senderName,
                             String recipientId, int ttl, JSONObject body) {
        return new MeshPacket(Ids.normalize(id), type, Ids.normalize(senderId), PeerInfo.cleanName(senderName),
                recipientId == null ? null : Ids.normalize(recipientId),
                Math.min(ttl, MAX_TTL), System.currentTimeMillis(), body, null, null);
    }

    static MeshPacket createSigned(String id, String type, String senderId, String senderName,
                                   String recipientId, int ttl, JSONObject body, String sig, String pubKey) {
        return new MeshPacket(Ids.normalize(id), type, Ids.normalize(senderId), PeerInfo.cleanName(senderName),
                recipientId == null ? null : Ids.normalize(recipientId),
                Math.min(ttl, MAX_TTL), System.currentTimeMillis(), body, sig, pubKey);
    }

    String getSigData() {
        return id + ":" + type + ":" + senderId + ":" + (recipientId == null ? "" : recipientId) + ":" + timestamp;
    }

    // ---- bodies ------------------------------------------------------------------------------

    static JSONObject textBody(String text, String replySenderId, String replyText) {
        JSONObject body = new JSONObject();
        put(body, "text", text);
        if (replySenderId != null && replyText != null) {
            JSONObject reply = new JSONObject();
            put(reply, "senderId", Ids.normalize(replySenderId));
            put(reply, "text", replyText);
            put(body, "reply", reply);
        }
        return body;
    }

    static JSONObject mediaBody(String data) {
        JSONObject body = new JSONObject();
        put(body, "data", data);
        return body;
    }

    static JSONObject mediaFileBody(long payloadId, String fileName, long fileSize) {
        JSONObject body = new JSONObject();
        put(body, "payloadId", payloadId);
        put(body, "fileName", fileName != null ? fileName : "");
        put(body, "fileSize", fileSize);
        return body;
    }

    static JSONObject reactBody(String targetId, String emoji) {
        JSONObject body = new JSONObject();
        put(body, "target", targetId);
        put(body, "emoji", emoji);
        return body;
    }

    static JSONObject deleteBody(String targetId) {
        JSONObject body = new JSONObject();
        put(body, "target", targetId);
        return body;
    }

    /** Body of an ack or read receipt: which message it is about. */
    static JSONObject receiptBody(String targetId) {
        return deleteBody(targetId);
    }

    // ---- wire format -------------------------------------------------------------------------

    String encode() {
        JSONObject j = new JSONObject();
        put(j, "v", VERSION);
        put(j, "id", id);
        put(j, "type", type);
        put(j, "senderId", senderId);
        put(j, "senderName", senderName);
        put(j, "recipientId", recipientId == null ? JSONObject.NULL : recipientId);
        put(j, "ttl", ttl);
        put(j, "timestamp", timestamp);
        put(j, "body", body);
        if (sig != null) put(j, "sig", sig);
        if (pubKey != null) put(j, "pubKey", pubKey);
        return j.toString();
    }

    /** Returns null unless the text is a complete, valid packet. Never trusts a peer's values. */
    static MeshPacket parse(String wire) {
        if (wire == null || wire.length() < 2 || wire.charAt(0) != '{') return null;
        try {
            JSONObject j = new JSONObject(wire);
            if (j.optInt("v", -1) != VERSION) return null;

            String id = string(j, "id");
            String type = string(j, "type");
            String senderId = string(j, "senderId");
            if (!Ids.isUuid(id) || !Ids.isUuid(senderId) || !isKnownType(type)) return null;

            String recipientId = null;
            if (!j.isNull("recipientId")) {
                recipientId = string(j, "recipientId");
                if (!Ids.isUuid(recipientId)) return null;
                recipientId = Ids.normalize(recipientId);
            }

            // Never trust a peer's hop count: cap it.
            int ttl = Math.min(j.optInt("ttl", 0), MAX_TTL);
            if (ttl <= 0) return null;

            JSONObject body = j.optJSONObject("body");
            if (body == null || !isValidBody(type, body)) return null;

            String sig = string(j, "sig");
            String pubKey = string(j, "pubKey");

            return new MeshPacket(Ids.normalize(id), type, Ids.normalize(senderId),
                    PeerInfo.cleanName(string(j, "senderName")), recipientId,
                    ttl, j.optLong("timestamp", 0L), body, sig, pubKey);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The copy to forward, or null when the hops are used up. */
    MeshPacket nextHop() {
        return ttl > 1 ? new MeshPacket(id, type, senderId, senderName, recipientId, ttl - 1, timestamp, body, sig, pubKey) : null;
    }

    // ---- helpers -----------------------------------------------------------------------------

    private static boolean isKnownType(String type) {
        return TYPE_TEXT.equals(type) || TYPE_IMAGE.equals(type) || TYPE_AUDIO.equals(type)
                || TYPE_IMAGE_FILE.equals(type) || TYPE_AUDIO_FILE.equals(type)
                || TYPE_REACT.equals(type) || TYPE_DELETE.equals(type) || TYPE_TYPING.equals(type)
                || TYPE_PROFILE.equals(type) || TYPE_ACK.equals(type) || TYPE_READ.equals(type);
    }

    private static boolean isValidBody(String type, JSONObject body) {
        switch (type) {
            case TYPE_TEXT: {
                if (!(body.opt("text") instanceof String)) return false;
                if (!body.has("reply")) return true;
                JSONObject reply = body.optJSONObject("reply");
                return reply != null && Ids.isUuid(string(reply, "senderId")) && string(reply, "text") != null;
            }
            case TYPE_IMAGE:
            case TYPE_AUDIO: {
                String data = string(body, "data");
                return data != null && !data.isEmpty();
            }
            case TYPE_IMAGE_FILE:
            case TYPE_AUDIO_FILE: {
                return body.has("payloadId");
            }
            case TYPE_PROFILE: {
                String photo = string(body, "data");
                return photo != null && !photo.isEmpty() && photo.length() <= MAX_PROFILE_CHARS;
            }
            case TYPE_REACT: {
                String emoji = string(body, "emoji");
                return Ids.isUuid(string(body, "target")) && emoji != null
                        && !emoji.isEmpty() && emoji.length() <= MAX_EMOJI_CHARS;
            }
            case TYPE_DELETE:
            case TYPE_ACK:
            case TYPE_READ:
                return Ids.isUuid(string(body, "target"));
            default:
                return true;
        }
    }

    /** The value only if it really is a JSON string. */
    static String string(JSONObject j, String key) {
        Object v = j.opt(key);
        return v instanceof String ? (String) v : null;
    }

    private static void put(JSONObject o, String key, Object value) {
        try {
            o.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
