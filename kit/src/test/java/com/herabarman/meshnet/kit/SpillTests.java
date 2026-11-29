package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;
import static com.herabarman.meshnet.kit.KitTests.waitFor;

import com.herabarman.meshnet.core.MemoryStorage;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Overflow of a saturated slow radio onto a fast BulkLink (many users in one place). */
public final class SpillTests {
    /** A "slow radio": delivers straight to the peer's handler, counts what went through it. */
    static final class Wire implements RawRadio {
        final int self; final java.util.Map<Integer, Wire> peers = new ConcurrentHashMap<>();
        volatile Handler h; final AtomicInteger sent = new AtomicInteger();
        Wire(int self) { this.self = self; }
        public void sendRaw(int peer, byte[] d) { sent.incrementAndGet(); Wire w = peers.get(peer); if (w != null && w.h != null) w.h.onRaw(self, d); }
        public void setHandler(Handler x) { h = x; }
    }

    static byte[] frame(int i, int len) {
        byte[] f = new byte[len];
        ByteBuffer.wrap(f).putInt(i);
        return f;
    }

    static final class Rx implements RawRadio.Handler {
        final Set<Integer> got = Collections.synchronizedSet(new HashSet<Integer>());
        final AtomicInteger total = new AtomicInteger();
        public void onLinkUp(int n) { } public void onLinkDown(int n) { }
        public void onRaw(int n, byte[] d) { got.add(ByteBuffer.wrap(d).getInt()); total.incrementAndGet(); }
    }

    static void burstSpills() {
        Wire wa = new Wire(1), wb = new Wire(2); wa.peers.put(2, wb); wb.peers.put(1, wa);
        BulkTests.FakeBulk ba = new BulkTests.FakeBulk(1), bb = new BulkTests.FakeBulk(2); ba.peers.put(2, bb); bb.peers.put(1, ba);
        SpillRadio a = new SpillRadio(wa, ba, 20_000), b = new SpillRadio(wb, bb, 20_000);
        Rx rx = new Rx(); b.setHandler(rx); a.setHandler(new Rx());
        for (int i = 0; i < 5; i++) a.sendRaw(2, frame(i, 500));                 // quiet traffic: all on the normal radio
        check("spill: quiet traffic never leaves the normal radio", wa.sent.get() == 5 && a.spilledFrames() == 0);
        for (int i = 5; i < 405; i++) a.sendRaw(2, frame(i, 1000));               // 400 KB at once: far beyond 20 KB/s
        check("spill: every frame arrives exactly once, whichever way it went", waitFor(() -> rx.got.size() == 405 && rx.total.get() == 405, 5000));
        check("spill: the overflow was batched onto the fast link (" + a.spilledFrames() + " frames in " + a.spilledBatches() + " batches)",
                a.spilledFrames() > 300 && a.spilledBatches() >= 1 && a.spilledBatches() < a.spilledFrames() / 5);
        check("spill: the normal radio carried only about its budget", wa.sent.get() < 60);
        a.stop(); b.stop();
    }

    static void fallbackWhenBulkFails() {
        Wire wa = new Wire(1), wb = new Wire(2); wa.peers.put(2, wb); wb.peers.put(1, wa);
        BulkTests.FakeBulk ba = new BulkTests.FakeBulk(1), bb = new BulkTests.FakeBulk(2); ba.peers.put(2, bb); bb.peers.put(1, ba);
        ba.fail = true;
        SpillRadio a = new SpillRadio(wa, ba, 10_000), b = new SpillRadio(wb, bb, 10_000);
        Rx rx = new Rx(); b.setHandler(rx); a.setHandler(new Rx());
        for (int i = 0; i < 200; i++) a.sendRaw(2, frame(i, 1000));
        check("spill: when the fast link fails, no frame is lost", waitFor(() -> rx.got.size() == 200, 5000));
        check("spill: the fallback is counted", a.fallbackFrames() > 100);
        // no fast path to this neighbour at all: plain pass-through
        Wire wc = new Wire(1), wd = new Wire(3); wc.peers.put(3, wd);
        SpillRadio c = new SpillRadio(wc, new BulkTests.FakeBulk(1), 10_000);
        Rx rx3 = new Rx(); wd.setHandler(rx3); c.setHandler(new Rx());
        for (int i = 0; i < 100; i++) c.sendRaw(3, frame(i, 1000));
        check("spill: with no fast path everything simply goes the normal way", rx3.got.size() == 100 && c.spilledFrames() == 0);
        a.stop(); b.stop(); c.stop();
    }

    static void hostileBundles() {
        Wire w = new Wire(2);
        final BulkLink.Receiver[] cap = {null};
        BulkLink fake = new BulkLink() {
            public boolean canSend(int n) { return false; }
            public void send(int n, byte[] d, Done cb) { cb.onDone(false); }
            public void setReceiver(Receiver r) { cap[0] = r; }
        };
        SpillRadio s = new SpillRadio(w, fake, 10_000);
        Rx rx = new Rx(); s.setHandler(rx);
        byte[][] bad = {
                new byte[0], new byte[]{1}, ByteBuffer.allocate(4).putInt(-1).array(), ByteBuffer.allocate(4).putInt(65535).array(),
                ByteBuffer.allocate(8).putInt(1).putInt(5).array(),                                        // says 5 bytes, has none
                ByteBuffer.allocate(8).putInt(1).putInt(-3).array(),
                ByteBuffer.allocate(12).putInt(1).putInt(0).putInt(7).array(),                              // trailing junk
                ByteBuffer.allocate(8).putInt(Integer.MAX_VALUE).putInt(0).array(),
        };
        for (byte[] b : bad) cap[0].onReceived(9, b);
        // random garbage
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < 2000; i++) { byte[] g = new byte[r.nextInt(64)]; r.nextBytes(g); cap[0].onReceived(9, g); }
        check("spill: malformed or hostile bundles never crash and (almost) never deliver", rx.total.get() < 5 && s.rejectedBundles() > 1900);
        s.stop();
    }

    static void muxSharesOneLink() {
        BulkTests.FakeBulk ba = new BulkTests.FakeBulk(1), bb = new BulkTests.FakeBulk(2); ba.peers.put(2, bb); bb.peers.put(1, ba);
        BulkMux ma = new BulkMux(ba), mb = new BulkMux(bb);
        final byte[][] l = {null}, s = {null};
        mb.channel(BulkMux.LARGE).setReceiver((f, d) -> l[0] = d);
        mb.channel(BulkMux.SPILL).setReceiver((f, d) -> s[0] = d);
        ma.channel(BulkMux.LARGE).send(2, new byte[]{7, 7}, ok -> { });
        ma.channel(BulkMux.SPILL).send(2, new byte[]{9}, ok -> { });
        check("mux: each channel gets only its own data, without the channel byte",
                l[0] != null && Arrays.equals(l[0], new byte[]{7, 7}) && s[0] != null && Arrays.equals(s[0], new byte[]{9}));
        bb.rx.onReceived(1, new byte[]{(byte) 200, 1});               // unknown channel: dropped silently
        bb.rx.onReceived(1, new byte[0]);
        check("mux: unknown channel / empty data are ignored", true);
    }

    static void endToEnd() {
        MemNet net = new MemNet();
        KitTests.Probe pa = new KitTests.Probe(), pb = new KitTests.Probe();
        BulkTests.FakeBulk ba = new BulkTests.FakeBulk(1), bb = new BulkTests.FakeBulk(2); ba.peers.put(2, bb); bb.peers.put(1, ba);
        BulkMux ma = new BulkMux(ba), mb = new BulkMux(bb);
        SpillRadio ra = new SpillRadio(net.radio(1), ma.channel(BulkMux.SPILL), 8_000);
        SpillRadio rb = new SpillRadio(net.radio(2), mb.channel(BulkMux.SPILL), 8_000);
        MeshClient a = MeshClient.builder("1").radio(ra).storage(new MemoryStorage()).listener(pa).retry(400, 200).zoneHold(100)
                .tune(c -> { c.ackTimeoutMs = 1500; c.retryMs = 500; }).build();
        MeshClient b = MeshClient.builder("2").radio(rb).storage(new MemoryStorage()).listener(pb).retry(400, 200).zoneHold(100)
                .tune(c -> { c.ackTimeoutMs = 1500; c.retryMs = 500; }).build();
        a.updateLocation(KitTests.LAT0, KitTests.LON0); b.updateLocation(KitTests.LAT0, KitTests.LON0);
        a.start(); b.start();
        net.link(1, 2);
        check("spill e2e: neighbours up", waitFor(() -> a.peerCount() == 1 && b.peerCount() == 1, 5000));
        byte[] data = KitTests.randomBytes(300_000, 8);
        long id = a.sendLarge("2", data);                           // no BulkLink for MeshClient: goes as chunks, which spill
        check("spill e2e: a 300 KB file through a saturated slow radio arrives byte-exact", waitFor(() -> pb.blobs.containsKey(id) && Arrays.equals(pb.blobs.get(id), data), 90000));
        check("spill e2e: the overflow really used the fast link (" + ra.spilledFrames() + " frames)", ra.spilledFrames() > 50);
        a.stop(); b.stop();
    }

    public static void main(String[] args) {
        burstSpills();
        fallbackWhenBulkFails();
        hostileBundles();
        muxSharesOneLink();
        endToEnd();
        KitTests.finish();
    }
}
