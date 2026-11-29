package com.herabarman.meshnet.kit;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * A person's contact as one short text for a QR code, a link or an NFC tag: user id + public key, signed with that same key
 * (proves the sender holds the key, and catches any damaged or edited copy). Scanning it in person is the strongest way to learn
 * a key, because no radio is involved: nobody on the mesh can swap it. Text form: {@code mesh1:<base64url>}; about 140 characters.
 */
public final class ContactCard {
    public static final String PREFIX = "mesh1:";
    static final byte VERSION = 1;
    static final int MAX_ID_BYTES = 64;
    private static final byte[] DOMAIN = "meshnet-contact-v1".getBytes(StandardCharsets.US_ASCII);

    public final String userId;
    public final byte[] publicKey;

    private ContactCard(String userId, byte[] publicKey) { this.userId = userId; this.publicKey = publicKey; }

    public String fingerprint() { return IdentityKeys.fingerprint(publicKey); }

    private static byte[] body(String userId, byte[] pub) {
        byte[] id = userId.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(1 + 1 + id.length + 1 + pub.length).put(VERSION).put((byte) id.length).put(id).put((byte) pub.length).put(pub).array();
    }

    private static byte[] signed(byte[] body) {
        byte[] m = new byte[DOMAIN.length + body.length];
        System.arraycopy(DOMAIN, 0, m, 0, DOMAIN.length);
        System.arraycopy(body, 0, m, DOMAIN.length, body.length);
        return m;
    }

    /** @throws IllegalArgumentException if the user id is empty or longer than 64 bytes in UTF-8 */
    public static String create(String userId, IdentityKeys keys) {
        byte[] id = userId.getBytes(StandardCharsets.UTF_8);
        if (id.length == 0 || id.length > MAX_ID_BYTES) throw new IllegalArgumentException("user id must be 1..64 bytes");
        byte[] body = body(userId, keys.publicRaw());
        byte[] sig = keys.sign(signed(body));
        byte[] all = new byte[body.length + sig.length];
        System.arraycopy(body, 0, all, 0, body.length);
        System.arraycopy(sig, 0, all, body.length, sig.length);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(all);
    }

    /** @return the verified card, or null for anything that is not an intact, correctly signed card (never throws) */
    public static ContactCard parse(String text) {
        try {
            if (text == null) return null;
            text = text.trim();
            if (!text.startsWith(PREFIX) || text.length() > 400) return null;
            byte[] all = Base64.getUrlDecoder().decode(text.substring(PREFIX.length()));
            ByteBuffer bb = ByteBuffer.wrap(all);
            if (bb.get() != VERSION) return null;
            int il = bb.get() & 0xFF;
            if (il == 0 || il > MAX_ID_BYTES || il > bb.remaining()) return null;
            byte[] id = new byte[il];
            bb.get(id);
            int kl = bb.get() & 0xFF;
            if (kl != 65 || kl > bb.remaining()) return null;                     // an uncompressed P-256 point
            byte[] pub = new byte[kl];
            bb.get(pub);
            int bodyLen = bb.position();
            byte[] sig = new byte[bb.remaining()];
            bb.get(sig);
            if (sig.length < 8 || sig.length > 80) return null;
            byte[] body = Arrays.copyOfRange(all, 0, bodyLen);
            if (!IdentityKeys.verify(pub, signed(body), sig)) return null;
            return new ContactCard(new String(id, StandardCharsets.UTF_8), pub);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
