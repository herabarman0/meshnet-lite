package com.herabarman.meshnet.kit;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Overflow protection for a slow radio. Wraps the normal radio (Bluetooth-class: BLE, Nearby over Bluetooth). While a link carries
 * no more than its budget (bytes per second, with a burst allowance) everything goes the normal way. When many users are in range
 * and a link is saturated, further frames to that neighbour are collected for a few milliseconds and sent as ONE batch over a fast
 * {@link BulkLink} (Nearby FILE payload which Nearby moves over Wi-Fi, TCP over Wi-Fi Direct / hotspot) instead of being queued
 * behind a slow radio. If the fast path is missing or fails, the frames go the normal way, so nothing is ever lost because of spill.
 * <p>
 * Frames are untouched (already framed, signed and end-to-end encrypted by the layers above), so a batch reveals nothing new.
 * Spilled frames may overtake normal ones: the mesh does not rely on order. Give the BulkLink a {@link BulkMux#SPILL} channel.
 */
public final class SpillRadio implements RawRadio {
    private final RawRadio primary;
    private final BulkLink spill;
    private final double budgetPerSec;
    private final double burst;
    private final int maxBatchBytes;
    private final long flushMs;
    private volatile Handler handler;
    private final Map<Integer, Bucket> buckets = new ConcurrentHashMap<>();
    private final Map<Integer, Batch> batches = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timer;
    private volatile long spilledFrames, spilledBatches, fallbackFrames, rejectedBundles;

    /**
     * @param budgetBytesPerSec what the primary radio can carry per neighbour (BLE ~ 20 000, Nearby over Bluetooth ~ 60 000)
     * @param maxBatchBytes     a batch is sent as soon as it reaches this size (default 256 KB)
     * @param flushMs           ... or this long after its first frame (default 25 ms)
     */
    public SpillRadio(RawRadio primary, BulkLink spill, double budgetBytesPerSec, int maxBatchBytes, long flushMs) {
        this.primary = primary;
        this.spill = spill;
        this.budgetPerSec = Math.max(1000, budgetBytesPerSec);
        this.burst = this.budgetPerSec / 2;
        this.maxBatchBytes = Math.max(4096, maxBatchBytes);
        this.flushMs = Math.max(1, flushMs);
        this.timer = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override public Thread newThread(Runnable r) { Thread t = new Thread(r, "spill-radio"); t.setDaemon(true); return t; }
        });
        spill.setReceiver(new BulkLink.Receiver() {
            @Override public void onReceived(int fromNode, byte[] data) { unbundle(fromNode, data); }
        });
    }

    public SpillRadio(RawRadio primary, BulkLink spill, double budgetBytesPerSec) { this(primary, spill, budgetBytesPerSec, 256 * 1024, 25); }

    public long spilledFrames() { return spilledFrames; }
    public long spilledBatches() { return spilledBatches; }
    public long fallbackFrames() { return fallbackFrames; }
    public long rejectedBundles() { return rejectedBundles; }

    private static final class Bucket {
        double tokens; long lastNanos;
        Bucket(double t) { tokens = t; lastNanos = System.nanoTime(); }
    }

    private static final class Batch {
        final List<byte[]> frames = new ArrayList<>();
        int bytes;
        boolean timerSet;
    }

    @Override public void setHandler(Handler h) {
        this.handler = h;
        primary.setHandler(h);
    }

    @Override public void sendRaw(int peer, byte[] data) {
        if (!fitsBudget(peer, data.length) && spill.canSend(peer)) { enqueue(peer, data); return; }
        primary.sendRaw(peer, data);
    }

    private boolean fitsBudget(int peer, int len) {
        Bucket b = buckets.get(peer);
        if (b == null) { b = new Bucket(burst); buckets.put(peer, b); }
        synchronized (b) {
            long now = System.nanoTime();
            b.tokens = Math.min(burst, b.tokens + (now - b.lastNanos) / 1e9 * budgetPerSec);
            b.lastNanos = now;
            if (b.tokens >= len) { b.tokens -= len; return true; }
            return false;
        }
    }

    private void enqueue(final int peer, byte[] data) {
        Batch b = batches.get(peer);
        if (b == null) { b = new Batch(); batches.put(peer, b); }
        boolean flushNow = false;
        synchronized (b) {
            b.frames.add(data);
            b.bytes += data.length + 4;
            if (b.bytes >= maxBatchBytes || b.frames.size() >= 60_000) flushNow = true;
            else if (!b.timerSet) {
                b.timerSet = true;
                final Batch fb = b;
                try {
                    timer.schedule(new Runnable() { @Override public void run() { flush(peer, fb); } }, flushMs, TimeUnit.MILLISECONDS);
                } catch (RuntimeException rejected) { flushNow = true; }
            }
        }
        if (flushNow) flush(peer, b);
    }

    private void flush(final int peer, Batch b) {
        final List<byte[]> frames;
        int size;
        synchronized (b) {
            if (b.frames.isEmpty()) { b.timerSet = false; return; }
            frames = new ArrayList<>(b.frames);
            size = b.bytes;
            b.frames.clear(); b.bytes = 0; b.timerSet = false;
        }
        ByteBuffer bb = ByteBuffer.allocate(4 + size);
        bb.putInt(frames.size());
        for (byte[] f : frames) { bb.putInt(f.length); bb.put(f); }
        spilledBatches++;
        spilledFrames += frames.size();
        spill.send(peer, bb.array(), new BulkLink.Done() {
            @Override public void onDone(boolean ok) {
                if (!ok) {                                           // the fast path failed: the slow radio still gets every frame
                    for (byte[] f : frames) { fallbackFrames++; primary.sendRaw(peer, f); }
                }
            }
        });
    }

    private void unbundle(int from, byte[] d) {
        Handler h = handler;
        if (h == null) return;
        try {
            ByteBuffer bb = ByteBuffer.wrap(d);
            int count = bb.getInt();
            if (count < 0 || count > d.length / 4) { rejectedBundles++; return; }       // each frame needs at least its 4-byte length
            List<byte[]> out = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int len = bb.getInt();
                if (len < 0 || len > bb.remaining()) { rejectedBundles++; return; }       // truncated or lying: drop the whole bundle
                byte[] f = new byte[len];
                bb.get(f);
                out.add(f);
            }
            if (bb.hasRemaining()) { rejectedBundles++; return; }
            for (byte[] f : out) h.onRaw(from, f);
        } catch (RuntimeException e) { rejectedBundles++; }
    }

    @Override public void drop(int peer) { buckets.remove(peer); primary.drop(peer); }
    @Override public void start() { primary.start(); spill.start(); }
    @Override public void stop() { primary.stop(); spill.stop(); timer.shutdownNow(); }
}
