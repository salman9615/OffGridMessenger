package com.example.offgridmessenger.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.UUID;
import org.json.JSONObject;
import org.junit.Test;

public class MeshPacketTest {
    private static final String ALICE = UUID.randomUUID().toString();
    private static final String BOB = UUID.randomUUID().toString();

    private static MeshPacket text(String text) {
        return MeshPacket.create(UUID.randomUUID().toString(), MeshPacket.TYPE_TEXT, ALICE, "Alice", BOB,
                MeshPacket.DIRECT_TTL, MeshPacket.textBody(text, null, null));
    }

    @Test
    public void textWithSeparatorCharactersSurvives() {
        String nasty = "naam:TYPE:data | \"quoted\" \\ back\nnewline \uD83D\uDE00 {\"x\":1}";
        MeshPacket parsed = MeshPacket.parse(text(nasty).encode());
        assertNotNull(parsed);
        assertEquals(nasty, parsed.body.optString("text"));
    }

    @Test
    public void headerFieldsRoundTrip() {
        MeshPacket sent = text("hi");
        MeshPacket got = MeshPacket.parse(sent.encode());
        assertNotNull(got);
        assertEquals(sent.id, got.id);
        assertEquals(MeshPacket.TYPE_TEXT, got.type);
        assertEquals(ALICE, got.senderId);
        assertEquals("Alice", got.senderName);
        assertEquals(BOB, got.recipientId);
        assertEquals(MeshPacket.DIRECT_TTL, got.ttl);
        assertEquals(sent.timestamp, got.timestamp);
    }

    @Test
    public void broadcastHasNoRecipient() {
        MeshPacket p = MeshPacket.create(UUID.randomUUID().toString(), MeshPacket.TYPE_TYPING, ALICE, "Alice",
                null, MeshPacket.MAX_TTL, new JSONObject());
        MeshPacket got = MeshPacket.parse(p.encode());
        assertNotNull(got);
        assertNull(got.recipientId);
    }

    @Test
    public void replyRoundTrips() {
        MeshPacket p = MeshPacket.create(UUID.randomUUID().toString(), MeshPacket.TYPE_TEXT, ALICE, "Alice", BOB,
                1, MeshPacket.textBody("answer", BOB, "question: really?"));
        MeshPacket got = MeshPacket.parse(p.encode());
        assertNotNull(got);
        JSONObject reply = got.body.optJSONObject("reply");
        assertEquals(BOB, reply.optString("senderId"));
        assertEquals("question: really?", reply.optString("text"));
    }

    @Test
    public void reactAndDeleteTargetAMessageId() {
        String target = UUID.randomUUID().toString();
        MeshPacket react = MeshPacket.create(UUID.randomUUID().toString(), MeshPacket.TYPE_REACT, ALICE, "Alice",
                BOB, 1, MeshPacket.reactBody(target, "\u2764\uFE0F"));
        MeshPacket del = MeshPacket.create(UUID.randomUUID().toString(), MeshPacket.TYPE_DELETE, ALICE, "Alice",
                BOB, 1, MeshPacket.deleteBody(target));
        assertEquals(target, MeshPacket.parse(react.encode()).body.optString("target"));
        assertEquals(target, MeshPacket.parse(del.encode()).body.optString("target"));
    }

    @Test
    public void deliveryAndReadReceiptsRoundTrip() {
        String target = UUID.randomUUID().toString();
        for (String type : new String[]{MeshPacket.TYPE_ACK, MeshPacket.TYPE_READ}) {
            MeshPacket p = MeshPacket.create(UUID.randomUUID().toString(), type, BOB, "Bob", ALICE,
                    MeshPacket.DIRECT_TTL, MeshPacket.receiptBody(target));
            MeshPacket got = MeshPacket.parse(p.encode());
            assertNotNull(got);
            assertEquals(type, got.type);
            assertEquals(BOB, got.senderId);
            assertEquals(ALICE, got.recipientId);
            assertEquals(target, got.body.optString("target"));
        }
    }

    @Test
    public void receiptsWithoutAValidTargetAreRejected() {
        assertNull(parseBody(MeshPacket.TYPE_ACK, MeshPacket.receiptBody("not-a-uuid")));
        assertNull(parseBody(MeshPacket.TYPE_READ, new JSONObject()));
        assertNotNull(parseBody(MeshPacket.TYPE_ACK, MeshPacket.receiptBody(UUID.randomUUID().toString())));
    }

    @Test
    public void oldColonFormatAndGarbageAreRejected() {
        assertNull(MeshPacket.parse("Ali:hello"));
        assertNull(MeshPacket.parse("MSG2|" + UUID.randomUUID() + "|5|Ali:hello"));
        assertNull(MeshPacket.parse(""));
        assertNull(MeshPacket.parse(null));
        assertNull(MeshPacket.parse("{not json"));
        assertNull(MeshPacket.parse("[]"));
    }

    @Test
    public void invalidFieldsAreRejected() throws Exception {
        JSONObject good = new JSONObject(text("hi").encode());

        assertNull(parseWith(good, "v", 2));
        assertNull(parseWith(good, "id", "not-a-uuid"));
        assertNull(parseWith(good, "senderId", "Alice"));
        assertNull(parseWith(good, "recipientId", "Bob"));
        assertNull(parseWith(good, "type", "exec"));
        assertNull(parseWith(good, "ttl", 0));
        assertNull(parseWith(good, "ttl", -3));
        assertNull(parseWith(good, "body", "just a string"));
        assertNull(parseWith(good, "body", new JSONObject()));      // text without "text"
        assertNull(parseWith(good, "body", new JSONObject().put("text", 42)));
    }

    @Test
    public void invalidBodiesAreRejected() {
        String target = UUID.randomUUID().toString();
        assertNull(parseBody(MeshPacket.TYPE_REACT, MeshPacket.reactBody("x", "\uD83D\uDC4D")));
        assertNull(parseBody(MeshPacket.TYPE_REACT, MeshPacket.reactBody(target, "")));
        assertNull(parseBody(MeshPacket.TYPE_REACT, MeshPacket.reactBody(target, "x".repeat(100))));
        assertNull(parseBody(MeshPacket.TYPE_DELETE, MeshPacket.deleteBody("nope")));
        assertNull(parseBody(MeshPacket.TYPE_IMAGE, MeshPacket.mediaBody("")));
        assertNotNull(parseBody(MeshPacket.TYPE_IMAGE, MeshPacket.mediaBody("QUJD")));
    }

    @Test
    public void hopCountIsCappedAndCountsDown() throws Exception {
        JSONObject j = new JSONObject(text("hi").encode());
        MeshPacket greedy = parseWith(j, "ttl", 9999);
        assertNotNull(greedy);
        assertEquals(MeshPacket.MAX_TTL, greedy.ttl);

        MeshPacket p = greedy;
        int hops = 0;
        while ((p = p.nextHop()) != null) {
            hops++;
            assertEquals(greedy.id, p.id);
            assertEquals(greedy.senderId, p.senderId);
        }
        assertEquals(MeshPacket.MAX_TTL - 1, hops);
        assertNull(text("direct").nextHop());
    }

    @Test
    public void uuidCaseIsNormalised() throws Exception {
        JSONObject j = new JSONObject(text("hi").encode());
        MeshPacket p = parseWith(j, "senderId", ALICE.toUpperCase());
        assertNotNull(p);
        assertEquals(ALICE, p.senderId);
    }

    @Test
    public void displayNameCannotChangeIdentityAndIsBounded() throws Exception {
        JSONObject j = new JSONObject(text("hi").encode());
        MeshPacket p = parseWith(j, "senderName", "Bob");   // Alice claims to be called "Bob"
        assertEquals(ALICE, p.senderId);
        assertFalse(BOB.equals(p.senderId));

        MeshPacket longName = parseWith(j, "senderName", "n".repeat(500));
        assertEquals(PeerInfo.MAX_NAME_CHARS, longName.senderName.length());
        assertEquals("Peer", parseWith(j, "senderName", "   ").senderName);
    }

    @Test
    public void idsRejectNonAsciiDigits() {
        assertTrue(Ids.isUuid(ALICE));
        assertFalse(Ids.isUuid("\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668-1234-1234-1234-123456789012"));
        assertFalse(Ids.isUuid(ALICE.substring(1)));
        assertFalse(Ids.isUuid(null));
    }

    private static MeshPacket parseWith(JSONObject base, String key, Object value) throws Exception {
        JSONObject copy = new JSONObject(base.toString());
        copy.put(key, value);
        return MeshPacket.parse(copy.toString());
    }

    private static MeshPacket parseBody(String type, JSONObject body) {
        return MeshPacket.parse(MeshPacket.create(UUID.randomUUID().toString(), type, ALICE, "Alice", BOB, 1, body).encode());
    }

    @Test
    public void profilePhotoPacketIsAcceptedOnlyWithSensibleData() {
        assertNotNull(parseBody(MeshPacket.TYPE_PROFILE, MeshPacket.mediaBody("/9j/4AAQSkZJRg==")));
        assertNull(parseBody(MeshPacket.TYPE_PROFILE, new JSONObject()));
        assertNull(parseBody(MeshPacket.TYPE_PROFILE, MeshPacket.mediaBody("")));
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i <= MeshPacket.MAX_PROFILE_CHARS; i++) huge.append('A');
        assertNull(parseBody(MeshPacket.TYPE_PROFILE, MeshPacket.mediaBody(huge.toString())));
    }
}
