package com.herabarman.meshnet.kit;

import static com.herabarman.meshnet.kit.KitTests.check;
import static com.herabarman.meshnet.kit.KitTests.waitFor;

import com.herabarman.meshnet.core.MemoryStorage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Robustness: real traffic from a busy scenario (texts, big files, blobs, SOS, location records, key exchange, voice-free) is recorded,
 * then replayed into a node thousands of times with bytes flipped, frames cut, grown, spliced and pure noise. The node must never throw
 * out of a handler, never print a stack trace from its engine thread, and must still work normally afterwards.
 */
public final class FuzzTests {
    static MeshClient client(MemNet net, KitTests.Probe p, String name, int node) {
        MeshClient c = MeshClient.builder(name).radio(net.radio(node)).storage(new MemoryStorage()).listener(p).retry(400, 200).zoneHold(100)
                .tune(Presets.both(Presets.mobileAdaptive(), cfg -> { cfg.ackTimeoutMs = 800; cfg.retryMs = 300; cfg.beaconMs = 2000; })).dtn(true).build();
        c.updateLocation(KitTests.LAT0, KitTests.LON0);
        c.start();
        return c;
    }

    public static void main(String[] args) throws Exception {
        final List<byte[]> seen = Collections.synchronizedList(new ArrayList<byte[]>());
        MemNet net = new MemNet();
        net.tap = f -> { if (seen.size() < 4000) seen.add(f); };
        KitTests.Probe pa = new KitTests.Probe(), pb = new KitTests.Probe();
        MeshClient a = client(net, pa, "1", 1), b = client(net, pb, "2", 2);
        net.link(1, 2);
        waitFor(() -> a.peerCount() == 1 && b.peerCount() == 1, 4000);
        for (int i = 0; i < 6; i++) a.sendText("2", "message number " + i);
        long l1 = a.sendLarge("2", KitTests.randomBytes(30_000, 1));
        long b1 = a.sendBlob("2", KitTests.randomBytes(20_000, 2));
        a.sendSos("2", "help at the bridge");
        b.sendText("1", "reply");
        waitFor(() -> pb.blobs.containsKey(l1) && pa.delivered.contains(l1), 30000);
        KitTests.sleep(2500);                                                   // beacons, hellos, gossip
        check("fuzz: recorded a realistic mix of frames (" + seen.size() + ")", seen.size() > 100);

        PrintStream realErr = System.err;
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        System.setErr(new PrintStream(errBuf, true));
        int thrown = 0, injected = 0;
        Random r = new Random(99);
        RawRadio.Handler hb = net.radioHandler(2);
        RawRadio.Handler ha = net.radioHandler(1);
        try {
            for (int i = 0; i < 40_000; i++) {
                byte[] f = seen.get(r.nextInt(seen.size())).clone();
                switch (r.nextInt(8)) {
                    case 0: f[r.nextInt(f.length)] ^= (byte) (1 << r.nextInt(8)); break;
                    case 1: for (int k = 0; k < 1 + r.nextInt(6); k++) f[r.nextInt(f.length)] = (byte) r.nextInt(256); break;
                    case 2: f = java.util.Arrays.copyOf(f, r.nextInt(f.length + 1)); break;
                    case 3: { byte[] g = java.util.Arrays.copyOf(f, f.length + r.nextInt(60)); for (int k = f.length; k < g.length; k++) g[k] = (byte) r.nextInt(256); f = g; break; }
                    case 4: { byte[] o = seen.get(r.nextInt(seen.size())); int cut = r.nextInt(Math.min(f.length, o.length) + 1); System.arraycopy(o, 0, f, 0, cut); break; }
                    case 5: f = new byte[r.nextInt(200)]; r.nextBytes(f); break;
                    case 6: if (f.length > 4) { f[r.nextInt(4)] = (byte) 0xFF; } break;
                    default: break;                                              // unchanged replay
                }
                try { if (r.nextBoolean()) hb.onRaw(1, f); else ha.onRaw(2, f); injected++; }   // as if the other phone sent it
                catch (Throwable t) { thrown++; if (thrown < 5) t.printStackTrace(); }
                if (i % 5000 == 0) KitTests.sleep(50);
            }
            KitTests.sleep(1500);
        } finally { System.setErr(realErr); }
        String err = errBuf.toString();
        int traces = err.split("Exception|Error", -1).length - 1;
        if (traces > 0) { String[] lines = err.split("\n"); for (int i = 0; i < Math.min(12, lines.length); i++) realErr.println("      " + lines[i]); }
        check("fuzz: " + injected + " hostile frames: no handler ever threw", thrown == 0);
        check("fuzz: nothing printed a stack trace from the engine thread (" + traces + ")", traces == 0);
        // The engine's flood guard drops a neighbour that sends hundreds of refused frames in 10 s; that is intended. A real radio
        // reconnects on its next scan, so the test does the same: cut whatever is left of the link and bring it back up.
        net.unlink(1, 2); KitTests.sleep(100); net.link(1, 2);
        check("fuzz: link comes back after the storm", waitFor(() -> a.peerCount() == 1 && b.peerCount() == 1, 5000));
        long id = a.sendLarge("2", KitTests.randomBytes(12_000, 7));
        long t = a.sendText("2", "still alive after the storm");
        boolean txt = waitFor(() -> pa.delivered.contains(t), 30000);
        boolean file = waitFor(() -> pa.delivered.contains(id), 30000);
        if (!txt || !file) { realErr.println("      A: " + a.diagnostics().replace("\n", " | ")); realErr.println("      B: " + b.diagnostics().replace("\n", " | ")); }
        check("fuzz: afterwards the node still delivers a text (" + txt + ") and a file (" + file + ")", txt && file);
        a.stop(); b.stop();
        KitTests.finish();
    }
}
