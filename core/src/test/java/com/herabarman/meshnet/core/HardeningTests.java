package com.herabarman.meshnet.core;

import static com.herabarman.meshnet.core.TestKit.check;

import java.nio.charset.StandardCharsets;

/** Zone flood limit and the official SHA-3 / SHAKE test values (NIST FIPS 202 examples). Plain main(). */
public final class HardeningTests {
    public static void main(String[] args) {
        keccakVectors();
        zoneRate(0, "off: every zone packet passes");
        zoneRate(5, "limit 5 a minute");
        TestKit.summary();
    }

    static String hx(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    static byte[] u(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    static void keccakVectors() {
        check("SHA3-256(\"\")", hx(Keccak.sha3_256(new byte[0])).equals("a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a"));
        check("SHA3-256(abc)", hx(Keccak.sha3_256(u("abc"))).equals("3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532"));
        check("SHA3-512(abc)", hx(Keccak.sha3_512(u("abc"))).equals("b751850b1a57168a5693cd924b6b096e08f621827444f70d884f5d0240d2712e10e116e9192af3c91a7ec57647e3934057340b4cf408d5a56592f8274eec53f0"));
        check("SHAKE128(\"\", 32)", hx(Keccak.shake128(new byte[0], 32)).equals("7f9c2ba4e88f827d616045507605853ed73b8093f6efbc88eb1a6eacfa66ef26"));
        check("SHAKE256(\"\", 32)", hx(Keccak.shake256(new byte[0], 32)).equals("46b9dd2b0ba88d13233b3feb743eeb243fcd52ea62b81b82b50c27646ed5762f"));
        byte[] long1 = new byte[1000];   // crosses several blocks: absorbing in pieces must equal absorbing at once
        for (int i = 0; i < long1.length; i++) long1[i] = (byte) i;
        check("SHAKE output is a prefix of a longer output", hx(Keccak.shake256(long1, 300)).startsWith(hx(Keccak.shake256(long1, 100))));
    }

    static void zoneRate(int limit, String what) {
        MeshConfig cfg = new MeshConfig();
        cfg.zoneFloodPerSourcePerMin = limit;
        TestKit.Net net = new TestKit.Net(cfg, 7);
        net.add(1, 1, 1.0);
        net.add(2, 2, 1.0);
        net.link(1, 2);
        int total = 20;
        for (int i = 0; i < total; i++) {
            Packet p = new Packet(Packet.TYPE_PUBLISH, 8, 150, 1000 + i, 1, Packet.zoneAddress(5), new byte[0], 0, 1, 5);
            net.nodes.get(2).onReceive(1, p.encode());
        }
        // an SOS-level zone packet is never held back by this limit
        Packet sos = new Packet(Packet.TYPE_PUBLISH, 8, Priority.SOS, 5000, 1, Packet.zoneAddress(5), new byte[0], 0, 1, 5);
        net.nodes.get(2).onReceive(1, sos.encode());
        Integer c = net.dropReasons.get("zone-rate");
        int dropped = c == null ? 0 : c;
        if (limit == 0) check(what + " (dropped " + dropped + ")", dropped == 0);
        else check(what + ": " + (total - limit) + " dropped, got " + dropped, dropped == total - limit);
        // another sender has its own allowance
        Packet other = new Packet(Packet.TYPE_PUBLISH, 8, 150, 6000, 3, Packet.zoneAddress(5), new byte[0], 0, 1, 5);
        int before = net.dropReasons.get("zone-rate") == null ? 0 : net.dropReasons.get("zone-rate");
        net.nodes.get(2).onReceive(1, other.encode());
        int after = net.dropReasons.get("zone-rate") == null ? 0 : net.dropReasons.get("zone-rate");
        check(what + ": a different sender is not affected", after == before);
        // the allowance comes back after a minute
        net.clock.run(61_000);
        Packet later = new Packet(Packet.TYPE_PUBLISH, 8, 150, 7000, 1, Packet.zoneAddress(5), new byte[0], 0, 1, 5);
        before = after;
        net.nodes.get(2).onReceive(1, later.encode());
        after = net.dropReasons.get("zone-rate") == null ? 0 : net.dropReasons.get("zone-rate");
        check(what + ": allowed again after a minute", after == before);
    }
}
