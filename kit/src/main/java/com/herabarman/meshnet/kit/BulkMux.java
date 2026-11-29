package com.herabarman.meshnet.kit;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets several users share ONE {@link BulkLink}: each user gets its own numbered channel (one byte is prepended on the wire and
 * stripped on arrival). Use it so MeshClient's big-file path ({@link #LARGE}) and {@link SpillRadio}'s overflow path ({@link #SPILL})
 * can run over the same Nearby / TCP link. The underlying link is started once and stopped when the last channel stops.
 */
public final class BulkMux {
    public static final int LARGE = 1;
    public static final int SPILL = 2;

    private final BulkLink base;
    private final Map<Integer, BulkLink.Receiver> receivers = new ConcurrentHashMap<>();
    private int users;

    public BulkMux(BulkLink base) {
        this.base = base;
        base.setReceiver(new BulkLink.Receiver() {
            @Override public void onReceived(int fromNode, byte[] data) {
                if (data.length < 1) return;
                BulkLink.Receiver r = receivers.get(data[0] & 0xFF);
                if (r != null) r.onReceived(fromNode, Arrays.copyOfRange(data, 1, data.length));
            }
        });
    }

    public BulkLink channel(final int id) {
        if (id < 0 || id > 255) throw new IllegalArgumentException("channel 0..255");
        return new BulkLink() {
            private boolean started;
            @Override public boolean canSend(int node) { return base.canSend(node); }
            @Override public void send(int node, byte[] data, Done cb) {
                byte[] w = new byte[data.length + 1];
                w[0] = (byte) id;
                System.arraycopy(data, 0, w, 1, data.length);
                base.send(node, w, cb);
            }
            @Override public void setReceiver(Receiver r) { if (r == null) receivers.remove(id); else receivers.put(id, r); }
            @Override public void start() {
                synchronized (BulkMux.this) { if (started) return; started = true; if (users++ == 0) base.start(); }
            }
            @Override public void stop() {
                synchronized (BulkMux.this) { if (!started) return; started = false; if (--users == 0) base.stop(); }
            }
        };
    }
}
