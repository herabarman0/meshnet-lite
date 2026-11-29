package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;
import static com.herabarman.meshnet.kit.KitTests.waitFor;

import java.util.Random;

/** Identity revocation: genuine statements spread and stick, forged or damaged ones never do. */
public final class SecurityTests {
    static final double LAT = 23.8, LON = 90.4;

    public static void main(String[] args) throws Exception {
        statementChecks();
        meshChecks();
        replayChecks();
        KitTests.finish();
    }

    static void statementChecks() {
        IdentityKeys k = IdentityKeys.generate(), other = IdentityKeys.generate();
        byte[] doc = Revocation.create("alice", k, 123456789L);
        Revocation r = Revocation.parse(doc);
        check("revocation: genuine statement parses and names user and key", r != null && r.userId.equals("alice") && java.util.Arrays.equals(r.publicKey, k.publicRaw()) && r.timeMs == 123456789L);
        int accepted = 0;
        for (int i = 0; i < doc.length; i++) for (int bit = 0; bit < 8; bit++) {
            byte[] d = doc.clone(); d[i] ^= (byte) (1 << bit);
            if (Revocation.parse(d) != null) accepted++;
        }
        check("revocation: no single flipped bit is ever accepted (" + doc.length * 8 + " tried)", accepted == 0);
        boolean cut = false;
        for (int n = 0; n < doc.length; n++) if (Revocation.parse(java.util.Arrays.copyOf(doc, n)) != null) cut = true;
        check("revocation: every truncation is refused", !cut);
        check("revocation: trailing bytes are refused", Revocation.parse(java.util.Arrays.copyOf(doc, doc.length + 1)) == null);
        // an attacker signs with HIS key but names Alice's key: must fail
        byte[] forged = doc.clone();
        System.arraycopy(other.publicRaw(), 0, forged, 2 + 5, 65);
        check("revocation: statement naming another key is refused", Revocation.parse(forged) == null);
        Random rnd = new Random(5); int bad = 0;
        for (int i = 0; i < 20000; i++) {
            byte[] g = new byte[rnd.nextInt(Revocation.MAX_BYTES + 20)]; rnd.nextBytes(g);
            if (g.length > 0 && rnd.nextBoolean()) g[0] = 1;
            try { if (Revocation.parse(g) != null) bad++; } catch (Throwable t) { bad += 1000; }
        }
        check("revocation: 20000 random byte strings never parse and never throw", bad == 0);
        check("revocation: null and empty are refused", Revocation.parse(null) == null && Revocation.parse(new byte[0]) == null);

        KeyDirectory kd = new KeyDirectory(new com.herabarman.meshnet.core.MemoryStorage());
        kd.put(7, k.publicRaw());
        check("keydir: key pinned before revocation", kd.get(7) != null && !kd.isRevoked(k.publicRaw()));
        java.util.List<Integer> hit = kd.revoke(k.publicRaw());
        check("keydir: revoke forgets the pinned key and reports the node", hit.size() == 1 && hit.get(0) == 7 && kd.get(7) == null);
        check("keydir: a revoked key is never pinned again", !kd.put(7, k.publicRaw()) && !kd.put(8, k.publicRaw()) && kd.get(7) == null);
        kd.replace(9, k.publicRaw());
        check("keydir: replace() cannot bring it back", kd.get(9) == null);
        check("keydir: other keys are unaffected", kd.put(7, other.publicRaw()) && kd.get(7) != null);
    }

    static void meshChecks() {
        MemNet net = new MemNet();
        ExtTests.N a = new ExtTests.N(net, 1, LAT, LON), b = new ExtTests.N(net, 2, LAT, LON), c = new ExtTests.N(net, 3, LAT, LON);
        net.link(1, 2); net.link(2, 3);
        waitFor(() -> a.c.peerCount() == 1 && b.c.peerCount() == 2 && c.c.peerCount() == 1, 4000);
        long m = a.c.sendText("2", "hello b"); long m2 = a.c.sendText("3", "hello c");
        check("revocation: before it, messages flow", waitFor(() -> a.p.delivered.contains(m) && a.p.delivered.contains(m2), 15000));
        check("revocation: (control) b's log shows the first message in the format the later check looks for", b.p.texts.values().contains("1:hello b"));
        byte[] aliceKey = a.c.identity().publicRaw();
        check("revocation: b and c have alice's key pinned", b.c.keyDirectory().get(1) != null && c.c.keyDirectory().get(1) != null);

        // someone with their OWN key tries to revoke alice: ignored
        IdentityKeys mallory = IdentityKeys.generate();
        byte[] fake = Revocation.create("1", mallory, System.currentTimeMillis());
        check("revocation: a statement signed by another key does not touch alice", b.c.addRevocation(fake) && b.c.keyDirectory().get(1) != null);

        byte[] doc = a.c.revokeMyIdentity();
        check("revocation: statement returned for publishing elsewhere", Revocation.parse(doc) != null);
        check("revocation: neighbour b forgets alice's key", waitFor(() -> b.c.keyDirectory().get(1) == null && b.c.keyDirectory().isRevoked(aliceKey), 5000));
        check("revocation: it spreads over a relay to c (two hops)", waitFor(() -> c.c.keyDirectory().get(1) == null && c.c.keyDirectory().isRevoked(aliceKey), 5000));
        check("revocation: the app is told (user and fingerprint)", waitFor(() -> b.p.revoked.contains("1"), 3000));

        long m3 = a.c.sendText("2", "after revocation");
        KitTests.sleep(2500);
        check("revocation: messages from the revoked key are no longer accepted", !b.p.texts.values().contains("1:after revocation"));

        // a phone that was offline during the broadcast learns it when it meets a neighbour
        ExtTests.N d = new ExtTests.N(net, 4, LAT, LON);
        net.link(3, 4);
        check("revocation: a late joiner is told by its first neighbour", waitFor(() -> d.c.keyDirectory().isRevoked(aliceKey), 6000));
        String card = ContactCard.create("1", a.c.identity());
        check("revocation: scanning the revoked key's contact card is refused", d.c.addContact(card) == MeshClient.ContactResult.REVOKED);
        // restart safety: revocation persisted
        check("revocation: stored on disk (survives restart)", !c.store.keys("rev-").isEmpty());
        ExtTests.stop(a, b, c, d);
    }

    /** Recorded traffic is replayed and re-addressed: nothing may be delivered twice, and nothing may be delivered under a forged sender. */
    static void replayChecks() throws Exception {
        final java.util.List<byte[]> rec = java.util.Collections.synchronizedList(new java.util.ArrayList<byte[]>());
        MemNet net = new MemNet();
        net.tap = f -> { if (rec.size() < 3000) rec.add(f); };
        ExtTests.N a = new ExtTests.N(net, 1, LAT, LON), b = new ExtTests.N(net, 2, LAT, LON);
        net.link(1, 2);
        waitFor(() -> a.c.peerCount() == 1 && b.c.peerCount() == 1, 4000);
        long last = 0;
        for (int i = 0; i < 6; i++) last = a.c.sendText("2", "msg " + i);
        final long fl = last;
        check("replay: six texts delivered first", waitFor(() -> b.p.order.size() == 6 && a.p.delivered.contains(fl), 15000));
        KitTests.sleep(1500);
        int texts = b.p.order.size(), aTexts = a.p.order.size();
        com.herabarman.meshnet.kit.RawRadio.Handler hb = net.radioHandler(2), ha = net.radioHandler(1);
        java.util.List<byte[]> copy; synchronized (rec) { copy = new java.util.ArrayList<byte[]>(rec); }
        for (int round = 0; round < 20; round++) for (byte[] f : copy) { hb.onRaw(1, f); ha.onRaw(2, f); }
        KitTests.sleep(1500);
        check("replay: " + copy.size() + " recorded frames replayed 20 times: no text delivered twice", b.p.order.size() == texts && a.p.order.size() == aTexts);

        // re-addressed copies: change the sender and the destination fields in the packet header (bytes 12-19 after the 1-byte link tag)
        int forged = 0;
        for (byte[] f : copy) {
            if (f.length < 31 || f[0] != 2) continue;
            for (int variant = 0; variant < 3; variant++) {
                byte[] g = f.clone();
                if (variant == 0) { g[1 + 11] ^= 0x7F; }                    // sender id
                else if (variant == 1) { g[1 + 15] ^= 0x7F; }               // destination id
                else { g[1 + 14] ^= 0x01; g[1 + 10] ^= 0x01; }
                hb.onRaw(1, g); ha.onRaw(2, g); forged++;
            }
        }
        KitTests.sleep(1500);
        boolean spoof = false;
        for (String t : b.p.texts.values()) if (!t.startsWith("1:")) spoof = true;
        for (String t : a.p.texts.values()) if (!t.startsWith("2:")) spoof = true;
        check("replay: " + forged + " re-addressed copies: nothing delivered under another sender, nothing new delivered", !spoof && b.p.order.size() == texts && a.p.order.size() == aTexts);
        net.unlink(1, 2); KitTests.sleep(100); net.link(1, 2);      // the flood guard may have dropped the noisy neighbour; a real radio reconnects
        waitFor(() -> a.c.peerCount() == 1 && b.c.peerCount() == 1, 5000);
        long t2 = a.c.sendText("2", "still works");
        check("replay: and the link still works normally afterwards", waitFor(() -> a.p.delivered.contains(t2) && b.p.order.contains("still works"), 15000));
        ExtTests.stop(a, b);
    }
}
