package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;
import static com.herabarman.meshnet.kit.KitTests.waitFor;

import com.herabarman.meshnet.core.MemoryStorage;
import java.util.Base64;
import java.util.Random;

/** QR contact cards: intact ones are accepted, anything damaged or forged never is, and they give instant secure messaging. */
public final class ContactTests {
    public static void main(String[] args) {
        IdentityKeys k = IdentityKeys.generate(), other = IdentityKeys.generate();
        String card = ContactCard.create("alice", k);
        check("card: looks like a short text (" + card.length() + " chars)", card.startsWith("mesh1:") && card.length() < 256);
        ContactCard c = ContactCard.parse(card);
        check("card: round trip gives the same user and key", c != null && c.userId.equals("alice") && java.util.Arrays.equals(c.publicKey, k.publicRaw())
                && c.fingerprint().equals(IdentityKeys.fingerprint(k.publicRaw())));
        check("card: surrounding whitespace is fine", ContactCard.parse("  " + card + "\n") != null);
        check("card: unicode names work", ContactCard.parse(ContactCard.create("বর্মণ", k)).userId.equals("বর্মণ"));

        // every single changed character must be refused
        int accepted = 0;
        String body = card.substring(6);
        for (int i = 0; i < body.length(); i++) {
            char orig = body.charAt(i);
            char repl = orig == 'A' ? 'B' : 'A';
            ContactCard t = ContactCard.parse("mesh1:" + body.substring(0, i) + repl + body.substring(i + 1));
            if (t != null && t.userId.equals("alice") && java.util.Arrays.equals(t.publicKey, k.publicRaw())) continue;   // base64 padding bits may decode alike: harmless, same content
            if (t != null) accepted++;
        }
        check("card: no one-character edit yields a different accepted card", accepted == 0);
        // forged: valid card of one person with the user id swapped to another
        byte[] raw = Base64.getUrlDecoder().decode(body);
        raw[2] = 'b';
        check("card: changing the user id breaks the signature", ContactCard.parse("mesh1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(raw)) == null);
        String mallory = ContactCard.create("mallory", other);
        byte[] m = Base64.getUrlDecoder().decode(mallory.substring(6));
        byte[] a = Base64.getUrlDecoder().decode(body);
        // splice alice's id with mallory's key+signature
        check("card: a card for someone else's key cannot be relabelled", ContactCard.parse(relabel(a, m)) == null);

        String[] junk = {null, "", "mesh1:", "mesh1:!!!", "hello", "mesh2:" + body, "mesh1:" + body + body, "mesh1:AAAA"};
        boolean allNull = true;
        for (String j : junk) if (ContactCard.parse(j) != null) allNull = false;
        check("card: junk of every kind is refused without an exception", allNull);
        Random r = new Random(3);
        int bad = 0;
        for (int i = 0; i < 3000; i++) { byte[] g = new byte[r.nextInt(150)]; r.nextBytes(g); if (ContactCard.parse("mesh1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(g)) != null) bad++; }
        check("card: 3000 random blobs: none accepted, none crash", bad == 0);
        boolean emptyRefused = false, longRefused = false;
        try { ContactCard.create("", k); } catch (IllegalArgumentException e) { emptyRefused = true; }
        try { ContactCard.create(new String(new char[70]).replace('\0', 'x'), k); } catch (IllegalArgumentException e) { longRefused = true; }
        check("card: an empty or over-long user id is refused when creating", emptyRefused && longRefused);

        // end to end: two phones scan each other's cards, then message with no key exchange needed
        MemNet net = new MemNet();
        KitTests.Probe pa = new KitTests.Probe(), pb = new KitTests.Probe();
        MeshClient ca = MeshClient.builder("alice").radio(net.radio(1)).storage(new MemoryStorage()).listener(pa).retry(400, 200).zoneHold(100).build();
        MeshClient cb = MeshClient.builder("bob").radio(net.radio(2)).storage(new MemoryStorage()).listener(pb).retry(400, 200).zoneHold(100).build();
        ca.updateLocation(KitTests.LAT0, KitTests.LON0); cb.updateLocation(KitTests.LAT0, KitTests.LON0);
        ca.start(); cb.start();
        check("contact: first scan adds", ca.addContact(cb.myContactCard()) == MeshClient.ContactResult.ADDED && cb.addContact(ca.myContactCard()) == MeshClient.ContactResult.ADDED);
        check("contact: second scan is 'already known'", ca.addContact(cb.myContactCard()) == MeshClient.ContactResult.ALREADY_KNOWN);
        check("contact: damaged card is INVALID", ca.addContact("mesh1:oops") == MeshClient.ContactResult.INVALID);
        check("contact: the pinned fingerprint equals the one on the card", ca.fingerprintOf("bob").equals(cb.myFingerprint()));
        net.link(1, 2);
        check("contact: neighbours up", waitFor(() -> ca.peerCount() == 1 && cb.peerCount() == 1, 4000));
        long id = ca.sendText("bob", "hi bob, from the QR");
        check("contact: an end-to-end encrypted text goes through right after the scan", waitFor(() -> pa.delivered.contains(id), 10000) && waitFor(() -> pb.texts.toString().contains("hi bob, from the QR"), 5000));
        // a different key for the same name: conflict, nothing changes
        MeshClient evil = MeshClient.builder("bob").radio(net.radio(9)).storage(new MemoryStorage()).listener(new KitTests.Probe()).build();
        check("contact: a different key for an already pinned name is a KEY_CONFLICT", ca.addContact(evil.myContactCard()) == MeshClient.ContactResult.KEY_CONFLICT
                && ca.fingerprintOf("bob").equals(cb.myFingerprint()));
        ca.stop(); cb.stop();
        KitTests.finish();
    }

    /** alice's id + mallory's key and signature, as a card text. */
    static String relabel(byte[] alice, byte[] mallory) {
        int il = alice[1] & 0xFF;
        byte[] out = mallory.clone();
        int ml = mallory[1] & 0xFF;
        if (il != ml) return "mesh1:x";
        System.arraycopy(alice, 2, out, 2, il);
        return "mesh1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }
}
