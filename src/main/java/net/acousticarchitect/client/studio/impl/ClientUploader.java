package net.acousticarchitect.client.studio.impl;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import net.acousticarchitect.core.cue.AudioFormat;
import net.acousticarchitect.network.AANetwork;
import net.acousticarchitect.network.s2c.UploadStatus;

/**
 * Client side of the chunked upload protocol: {@code UploadInit}, wait for {@code UploadStatus}, then send
 * {@code UploadChunk}s of {@link AANetwork#UPLOAD_CHUNK_BYTES} bytes (the last one shorter) a few per client tick,
 * resuming where the server says after {@code RETRY_LATER}. The server runs one upload session per player, so jobs
 * are strictly sequential; the rest wait in a queue. Client thread only; no Minecraft classes, so it is unit-testable
 * with a fake {@link Transport} and clock.
 */
final class ClientUploader {
    /** Chunks sent per {@link #tick()}. */
    static final int CHUNKS_PER_TICK = 2;
    /** Chunks sent but not yet acknowledged by a status. */
    static final int WINDOW = 8;
    static final long RETRY_BASE_MILLIS = 250L;
    static final long RETRY_MAX_MILLIS = 2_000L;
    /** A job with no status from the server for this long fails. */
    static final long TIMEOUT_MILLIS = 30_000L;
    static final String TIMEOUT_KEY = "error.acoustic_architect.upload_timeout";

    /** Sends the two upload messages. */
    interface Transport {
        void sendInit(String sha256, int byteSize, AudioFormat format, String displayName);

        void sendChunk(String sha256, int index, byte[] bytes);
    }

    /** Outcome callbacks of one job, invoked on the client thread. */
    interface Callbacks {
        /** Share of chunks the server has acknowledged, 0..1. */
        void progress(float fraction);

        void done();

        void failed(String reasonKey);
    }

    record Job(String sha256, byte[] data, AudioFormat format, String displayName, Callbacks callbacks) {
    }

    private enum Phase { AWAIT_INIT, SENDING }

    private static final class Active {
        final Job job;
        final int chunkCount;
        Phase phase = Phase.AWAIT_INIT;
        int cursor;
        int acked;
        long lastActivity;
        long resumeAt;
        long backoff = RETRY_BASE_MILLIS;
        float reported = -1f;

        Active(Job job, long now) {
            this.job = job;
            this.chunkCount = (job.data().length + AANetwork.UPLOAD_CHUNK_BYTES - 1) / AANetwork.UPLOAD_CHUNK_BYTES;
            this.lastActivity = now;
        }
    }

    private final Transport transport;
    private final LongSupplier millis;
    private final ArrayDeque<Job> queue = new ArrayDeque<>();
    @Nullable
    private Active active;

    ClientUploader(Transport transport, LongSupplier millis) {
        this.transport = transport;
        this.millis = millis;
    }

    /** Queues a job; it starts at once when nothing else is uploading. */
    void enqueue(Job job) {
        if (job.data().length < 1) {
            throw new IllegalArgumentException("nothing to upload");
        }
        queue.add(job);
        if (active == null) {
            startNext();
        }
    }

    boolean isIdle() {
        return active == null && queue.isEmpty();
    }

    /** Jobs waiting behind the active one. */
    int queued() {
        return queue.size();
    }

    /** Call once per client tick. */
    void tick() {
        Active a = active;
        if (a == null) {
            if (!queue.isEmpty()) {
                startNext();
            }
            return;
        }
        long now = millis.getAsLong();
        if (now - a.lastActivity > TIMEOUT_MILLIS) {
            finish(a, TIMEOUT_KEY);
            return;
        }
        if (a.phase == Phase.SENDING && now >= a.resumeAt) {
            int sent = 0;
            while (sent < CHUNKS_PER_TICK && a.cursor < a.chunkCount && a.cursor - a.acked < WINDOW) {
                sendChunk(a, a.cursor++);
                sent++;
            }
        }
    }

    /** A status message from the server (client thread). Messages about other files are ignored. */
    void onStatus(UploadStatus status) {
        Active a = active;
        if (a == null || !a.job.sha256().equals(status.sha256())) {
            return;
        }
        long now = millis.getAsLong();
        a.lastActivity = now;
        switch (status.status()) {
            case ALREADY_EXISTS, COMPLETE -> finish(a, null);
            case REJECTED -> finish(a, status.reasonKey());
            case NEED_CHUNKS -> {
                int next = Math.min(status.nextChunk(), a.chunkCount);
                a.backoff = RETRY_BASE_MILLIS;
                if (a.phase == Phase.AWAIT_INIT) {
                    a.phase = Phase.SENDING;
                    a.cursor = next;
                    a.acked = next;
                } else {
                    a.acked = Math.max(a.acked, next);
                }
                report(a);
            }
            case RETRY_LATER -> {
                if (a.phase == Phase.SENDING && status.nextChunk() >= a.acked) {
                    a.cursor = Math.min(a.cursor, status.nextChunk());
                    a.resumeAt = now + a.backoff;
                    a.backoff = Math.min(RETRY_MAX_MILLIS, a.backoff * 2L);
                }
            }
        }
    }

    private void startNext() {
        Job job = queue.poll();
        if (job == null) {
            return;
        }
        Active a = new Active(job, millis.getAsLong());
        active = a;
        report(a);
        transport.sendInit(job.sha256(), job.data().length, job.format(), job.displayName());
    }

    private void sendChunk(Active a, int index) {
        byte[] data = a.job.data();
        int from = index * AANetwork.UPLOAD_CHUNK_BYTES;
        int to = Math.min(data.length, from + AANetwork.UPLOAD_CHUNK_BYTES);
        transport.sendChunk(a.job.sha256(), index, Arrays.copyOfRange(data, from, to));
    }

    private void report(Active a) {
        float p = a.chunkCount == 0 ? 1f : Math.min(1f, (float) a.acked / a.chunkCount);
        if (p != a.reported) {
            a.reported = p;
            a.job.callbacks().progress(p);
        }
    }

    private void finish(Active a, @Nullable String failureKey) {
        if (active != a) {
            return;
        }
        active = null;
        try {
            if (failureKey == null) {
                a.job.callbacks().progress(1f);
                a.job.callbacks().done();
            } else {
                a.job.callbacks().failed(failureKey);
            }
        } finally {
            if (active == null) {
                startNext();
            }
        }
    }
}
