package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** A neighbour's zone gossip is bounded: size per message, rate per neighbour, zone range. */
public final class GossipTests {
    public static void main(String[] args) throws Exception {
        Class<?> c = Class.forName("com.herabarman.meshnet.kit.MeshClient$DynZones");
        Constructor<?> k = c.getDeclaredConstructor(int.class, com.herabarman.meshnet.core.StorageAdapter.class);
        k.setAccessible(true);
        Object z = k.newInstance(1, null);
        Method learn = c.getDeclaredMethod("learnGossip", int.class, int[].class);
        learn.setAccessible(true);
        Method zoneOf = c.getDeclaredMethod("zoneOf", int.class);
        zoneOf.setAccessible(true);
        Method setZone = null;
        java.lang.reflect.Field my = c.getDeclaredField("myZone");
        my.setAccessible(true);
        my.setInt(z, 99);

        int[] ok = {10, 3, 11, 4};
        learn.invoke(z, 7, ok);
        check("normal gossip is learned", (Integer) zoneOf.invoke(z, 10) == 3 && (Integer) zoneOf.invoke(z, 11) == 4);

        learn.invoke(z, 7, new int[]{20, 70000, 21, -5, -3, 2, 0, 2});
        check("zone out of range / negative / bad node ids are ignored", (Integer) zoneOf.invoke(z, 20) == 99 && (Integer) zoneOf.invoke(z, 21) == 99);

        int[] big = new int[400];
        for (int i = 0; i < 200; i++) { big[2 * i] = 1000 + i; big[2 * i + 1] = 5; }
        learn.invoke(z, 8, big);
        check("one message teaches at most 64 nodes", (Integer) zoneOf.invoke(z, 1063) == 5 && (Integer) zoneOf.invoke(z, 1064) == 99);

        for (int r = 0; r < 10; r++) {
            int[] b = new int[128];
            for (int i = 0; i < 64; i++) { b[2 * i] = 5000 + r * 64 + i; b[2 * i + 1] = 6; }
            learn.invoke(z, 9, b);
        }
        int learned = 0;
        for (int i = 0; i < 640; i++) if ((Integer) zoneOf.invoke(z, 5000 + i) == 6) learned++;
        check("one neighbour can teach at most 256 entries a minute (" + learned + ")", learned == 256);

        learn.invoke(z, 12, new int[]{6000, 7});
        check("another neighbour has its own allowance", (Integer) zoneOf.invoke(z, 6000) == 7);
        KitTests.finish();
    }
}
