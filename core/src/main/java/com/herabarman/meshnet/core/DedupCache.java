package com.herabarman.meshnet.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Remembers recently seen message ids. Entries expire by time and by size cap. */
public final class DedupCache {
    private final long ttlMs;
    private final LinkedHashMap<Long, Long> seen;

    // Optional long memory: ids pushed out by the size cap while still valid go into a Bloom filter (a few KB for thousands of ids), so a busy
    // node keeps rejecting old floods without keeping every id. Two generations rotate every ttl, so an id is remembered between 1x and 2x the ttl.
    // A Bloom filter can wrongly say "seen" for a NEW id (about 0.1% with the sizes used by Presets.bigMesh()); the sender's retry carries a new
    // attempt number and is not affected for the reliable path, but leave bloomBits at 0 where even that is unacceptable.
    private long[] bloomCur, bloomPrev;
    private final int bloomMask;
    private long bloomGenStart = Long.MIN_VALUE, lastNow;
    public long bloomHits;

    public DedupCache(int maxEntries, long ttlMs) { this(maxEntries, ttlMs, 0); }

    /** @param bloomBits size of the long-memory filter in bits (rounded down to a power of two, at least 1024); 0 = off (exactly the old behaviour) */
    public DedupCache(final int maxEntries, long ttlMs, int bloomBits) {
        this.ttlMs = ttlMs;
        int bits = bloomBits <= 0 ? 0 : Math.max(1024, Integer.highestOneBit(bloomBits));
        this.bloomMask = bits - 1;
        if (bits > 0) { bloomCur = new long[bits / 64]; bloomPrev = new long[bits / 64]; }
        this.seen = new LinkedHashMap<Long, Long>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Long> eldest) {
                boolean over = size() > maxEntries;
                if (over && bloomCur != null && eldest.getValue() > lastNow) bloomAdd(eldest.getKey());
                return over;
            }
        };
    }

    private static int h(long id, int i) {
        long x = id * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL;
        x ^= x >>> 33; x *= 0xFF51AFD7ED558CCDL; x ^= x >>> 33;
        return (int) x;
    }

    private void bloomAdd(long id) {
        for (int i = 0; i < 3; i++) { int b = h(id, i) & bloomMask; bloomCur[b >>> 6] |= 1L << (b & 63); }
    }

    private boolean bloomHas(long id) {
        for (long[] g : new long[][]{bloomCur, bloomPrev}) {
            boolean all = true;
            for (int i = 0; i < 3 && all; i++) { int b = h(id, i) & bloomMask; all = (g[b >>> 6] & (1L << (b & 63))) != 0; }
            if (all) return true;
        }
        return false;
    }

    private void rotate(long nowMs) {
        lastNow = nowMs;
        if (bloomCur == null) return;
        if (bloomGenStart == Long.MIN_VALUE) bloomGenStart = nowMs;
        if (nowMs - bloomGenStart >= ttlMs) {
            long[] t = bloomPrev; bloomPrev = bloomCur; bloomCur = t;
            java.util.Arrays.fill(bloomCur, 0L);
            bloomGenStart = nowMs;
        }
    }

    /** @return true if this id was not seen (or its entry expired); it is now recorded. */
    public boolean firstSeen(long msgId, long nowMs) {
        rotate(nowMs);
        Long expires = seen.get(msgId);
        if (expires != null && expires > nowMs) return false;
        if (expires == null && bloomCur != null && bloomHas(msgId)) { bloomHits++; return false; }
        seen.remove(msgId);
        seen.put(msgId, nowMs + ttlMs);
        return true;
    }

    /** Has this id been recorded (and not expired)? Does not record it. */
    public boolean contains(long msgId, long nowMs) {
        Long expires = seen.get(msgId);
        if (expires == null && bloomCur != null) return bloomHas(msgId);
        return expires != null && expires > nowMs;
    }

    /** Record an id without asking. */
    public void mark(long msgId, long nowMs) { rotate(nowMs); seen.remove(msgId); seen.put(msgId, nowMs + ttlMs); }

    public int size() {
        return seen.size();
    }
}
