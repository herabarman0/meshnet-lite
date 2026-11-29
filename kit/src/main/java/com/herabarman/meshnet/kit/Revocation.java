package com.herabarman.meshnet.kit;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * "This key is no longer mine": a statement signed with the key it revokes. Anyone can verify it from the bytes alone,
 * relays pass it on unchanged, and nobody can forge one for a key they do not hold. A revoked key is never pinned again.
 *
 * Only the holder of the key can revoke it, so keep a backup of the identity key (IdentityKeys.privateEncoded()) somewhere safe. If the key
 * is lost AND not backed up, other people can still be told by their user to remove the contact by hand (KeyDirectory.revoke).
 * A revocation does not say which key replaces it: a thief could point to his own. Re-add the real person with a new contact card.
 *
 * Wire: version(1)=1 | idLen(1) | userId | pub(65) | time(8) | sigLen(1) | sig. Signature over "mn-revoke-v1" + everything before it.
 */
public final class Revocation {
    public static final int MAX_BYTES = 1 + 1 + 255 + 65 + 8 + 1 + 80;
    private static final byte[] TAG = "mn-revoke-v1".getBytes(StandardCharsets.US_ASCII);

    public final String userId;
    public final byte[] publicKey;
    public final long timeMs;
    public final byte[] raw;

    private Revocation(String u, byte[] k, long t, byte[] raw) { userId = u; publicKey = k; timeMs = t; this.raw = raw; }

    public static byte[] create(String userId, IdentityKeys keys, long nowMs) {
        byte[] id = userId.getBytes(StandardCharsets.UTF_8);
        if (id.length == 0 || id.length > 255) throw new IllegalArgumentException("user id length");
        byte[] pub = keys.publicRaw();
        byte[] body = ByteBuffer.allocate(1 + 1 + id.length + 65 + 8).put((byte) 1).put((byte) id.length).put(id).put(pub).putLong(nowMs).array();
        byte[] sig = keys.sign(signed(body));
        return ByteBuffer.allocate(body.length + 1 + sig.length).put(body).put((byte) sig.length).put(sig).array();
    }

    private static byte[] signed(byte[] body) {
        return ByteBuffer.allocate(TAG.length + body.length).put(TAG).put(body).array();
    }

    /** @return the statement if it is well formed and genuinely signed by the key it names, else null. Never throws. */
    public static Revocation parse(byte[] b) {
        try {
            if (b == null || b.length < 76 || b.length > MAX_BYTES || b[0] != 1) return null;
            ByteBuffer r = ByteBuffer.wrap(b);
            r.get();
            int il = r.get() & 0xFF;
            if (il == 0 || b.length < 1 + 1 + il + 65 + 8 + 1) return null;
            byte[] id = new byte[il];
            r.get(id);
            byte[] pub = new byte[65];
            r.get(pub);
            long t = r.getLong();
            int sl = r.get() & 0xFF;
            if (sl == 0 || r.remaining() != sl) return null;
            byte[] sig = new byte[sl];
            r.get(sig);
            byte[] body = Arrays.copyOfRange(b, 0, b.length - 1 - sl);
            if (!IdentityKeys.verify(pub, signed(body), sig)) return null;
            return new Revocation(new String(id, StandardCharsets.UTF_8), pub, t, b.clone());
        } catch (RuntimeException e) {
            return null;
        }
    }
}
