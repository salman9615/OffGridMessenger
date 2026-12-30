package com.example.offgridmessenger.mesh;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.Test;

public class PeerInfoTest {
    @Test
    public void endpointNameRoundTrips() {
        String id = UUID.randomUUID().toString();
        PeerInfo parsed = PeerInfo.fromEndpointName(new PeerInfo(id, "Ali").toEndpointName());
        assertNotNull(parsed);
        assertEquals(id, parsed.id);
        assertEquals("Ali", parsed.name);
    }

    @Test
    public void nameMayContainSeparators() {
        String id = UUID.randomUUID().toString();
        PeerInfo parsed = PeerInfo.fromEndpointName(new PeerInfo(id, "a:b|c:d").toEndpointName());
        assertNotNull(parsed);
        assertEquals(id, parsed.id);
        assertEquals("a:b|c:d", parsed.name);
    }

    @Test
    public void sameNameDifferentIdAreDifferentPeers() {
        PeerInfo a = new PeerInfo(UUID.randomUUID().toString(), "Ali");
        PeerInfo b = new PeerInfo(UUID.randomUUID().toString(), "Ali");
        assertFalse(a.equals(b));
        assertFalse(a.shortId().equals(b.shortId()));
    }

    @Test
    public void namesWithoutAnIdAreRejected() {
        assertNull(PeerInfo.fromEndpointName("Ali"));
        assertNull(PeerInfo.fromEndpointName(null));
        assertNull(PeerInfo.fromEndpointName(""));
        assertNull(PeerInfo.fromEndpointName("not-a-uuid-not-a-uuid-not-a-uuid-xx|Ali"));
        assertNull(PeerInfo.fromEndpointName(UUID.randomUUID() + "|"));
        assertNull(PeerInfo.fromEndpointName(UUID.randomUUID() + "Ali"));
    }

    @Test
    public void longNamesAreCutOnACharacterBoundary() {
        String id = UUID.randomUUID().toString();
        String name = "\uD83D\uDE00".repeat(30);   // 4 bytes each
        String endpointName = new PeerInfo(id, name).toEndpointName();
        PeerInfo parsed = PeerInfo.fromEndpointName(endpointName);
        assertNotNull(parsed);
        assertTrue(parsed.name.getBytes(StandardCharsets.UTF_8).length <= PeerInfo.MAX_NAME_BYTES);
        assertEquals(0, parsed.name.length() % 2);   // never half a surrogate pair
        assertTrue(endpointName.getBytes(StandardCharsets.UTF_8).length <= 36 + 1 + PeerInfo.MAX_NAME_BYTES);
    }
}
