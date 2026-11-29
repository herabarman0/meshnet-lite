package com.herabarman.meshnet.kit;

import com.herabarman.meshnet.core.StorageAdapter;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who has which public key. Trust on first use: the first key seen for a node is pinned. A different
 * key later is NOT accepted silently: put() returns false and the listener is told, and the app can
 * show both fingerprints and call replace() if the user agrees.
 */
public final class KeyDirectory {
    public interface ChangeListener {
        void onKeyChanged(int node, byte[] pinned, byte[] offered);
    }

    private final StorageAdapter store;
    private final Map<Integer, byte[]> keys = new ConcurrentHashMap<>();
    private volatile ChangeListener listener;
    private final java.util.Set<String> revoked = java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    public KeyDirectory(StorageAdapter store) { this.store = store; }

    public void setListener(ChangeListener l) { this.listener = l; }

    private static String revKey(byte[] raw) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(raw);
            StringBuilder sb = new StringBuilder("rev-");
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** Has this key been revoked by its owner (or by the user, by hand)? Revoked keys are never pinned again. */
    public boolean isRevoked(byte[] raw) {
        return raw != null && (revoked.contains(revKey(raw)) || (store != null && store.get(revKey(raw)) != null));
    }

    /**
     * Never trust this key again: forget it for every node it was pinned for.
     * @return the nodes that had it pinned (the caller should drop their sessions)
     */
    public java.util.List<Integer> revoke(byte[] raw) {
        String k = revKey(raw);
        revoked.add(k);
        if (store != null) store.put(k, new byte[]{1});
        java.util.List<Integer> hit = new java.util.ArrayList<>();
        for (Map.Entry<Integer, byte[]> e : keys.entrySet()) if (Arrays.equals(e.getValue(), raw)) hit.add(e.getKey());
        if (store != null) for (String sk : store.keys("key-")) {
            try {
                int node = Integer.parseInt(sk.substring(4));
                if (!hit.contains(node) && Arrays.equals(store.get(sk), raw)) hit.add(node);
            } catch (NumberFormatException ignore) { }
        }
        for (int node : hit) { keys.remove(node); if (store != null) store.remove("key-" + node); }
        return hit;
    }

    public byte[] get(int node) {
        byte[] k = keys.get(node);
        if (k == null && store != null) {
            k = store.get("key-" + node);
            if (k != null) keys.put(node, k);
        }
        return k;
    }

    /** @return true if the key is new (now pinned) or equal to the pinned one; false if it differs */
    public boolean put(int node, byte[] raw) {
        if (isRevoked(raw)) return false;
        byte[] old = get(node);
        if (old == null) {
            keys.put(node, raw.clone());
            if (store != null) store.put("key-" + node, raw.clone());
            return true;
        }
        if (Arrays.equals(old, raw)) return true;
        ChangeListener l = listener;
        if (l != null) l.onKeyChanged(node, old, raw);
        return false;
    }

    /** The user has verified the new key: pin it instead of the old one. */
    public void replace(int node, byte[] raw) {
        if (isRevoked(raw)) return;
        keys.put(node, raw.clone());
        if (store != null) store.put("key-" + node, raw.clone());
    }
}
