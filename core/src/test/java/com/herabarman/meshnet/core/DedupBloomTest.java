package com.herabarman.meshnet.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class DedupBloomTest {
    @Test
    void offByDefaultBehavesExactlyAsBefore() {
        DedupCache c = new DedupCache(3, 100000);
        for (long i = 1; i <= 4; i++) assertTrue(c.firstSeen(i, 0));
        assertTrue(c.firstSeen(1L, 1), "id 1 was pushed out by the size cap: without a filter it is forgotten");
    }

    @Test
    void pushedOutIdsAreStillRejectedWithTheFilter() {
        DedupCache c = new DedupCache(100, 100000, 1 << 18);
        Random r = new Random(1);
        long[] ids = new long[2000];
        for (int i = 0; i < ids.length; i++) { ids[i] = r.nextLong(); assertTrue(c.firstSeen(ids[i], 10)); }
        assertEquals(100, c.size());
        int missed = 0;
        for (long id : ids) if (c.firstSeen(id, 20)) missed++;
        assertEquals(0, missed, "every id seen within the ttl is still a duplicate, even if the exact cache dropped it");
    }

    @Test
    void falsePositivesStayRare() {
        DedupCache c = new DedupCache(4096, 100000, 1 << 18);
        Random r = new Random(2);
        for (int i = 0; i < 8192; i++) c.firstSeen(r.nextLong(), 5);          // 4096 of them end up only in the filter
        int wrong = 0, tries = 100000;
        Random q = new Random(3);
        for (int i = 0; i < tries; i++) if (c.contains(q.nextLong(), 6)) wrong++;     // contains() does not record, so the filter is not filled by the probing itself
        assertTrue(wrong * 1000 < tries * 5, "false positives under 0.5%: " + wrong + " of " + tries);
    }

    @Test
    void filterForgetsAfterTwoTtls() {
        DedupCache c = new DedupCache(2, 1000, 1 << 12);
        for (long i = 1; i <= 3; i++) c.firstSeen(i, 0);                      // id 1 is pushed into the filter
        assertFalse(c.firstSeen(1L, 500));
        c.firstSeen(100, 1200);                                              // first rotation
        c.firstSeen(101, 2500);                                              // second rotation: the old generation is gone
        assertTrue(c.firstSeen(1L, 2600), "after two ttls it is forgotten, memory does not grow forever");
    }

    @Test
    void nodeConfigDefaultsStayOff() {
        assertEquals(0, new MeshConfig().dedupBloomBits);
    }
}
