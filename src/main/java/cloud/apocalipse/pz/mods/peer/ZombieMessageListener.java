package cloud.apocalipse.pz.mods.peer;

import cloud.apocalipse.pz.api.events.JavaEvents;
import cloud.apocalipse.pz.api.events.LocalZombieUpdate;
import cloud.apocalipse.pz.api.events.OnJavaEvent;
import cloud.apocalipse.pz.api.peer.DeliveryThread;
import cloud.apocalipse.pz.api.peer.OnPeerMessage;
import cloud.apocalipse.pz.api.peer.PeerEvents;
import cloud.apocalipse.pz.api.peer.PeerMessage;
import cloud.apocalipse.pz.api.peer.ZombieSyncBatch;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class ZombieMessageListener {
    private static final String SYNC_COMMAND = ZombieSyncBatch.COMMAND;
    private static final int PUMP_MILLIS = 20;
    private static final int PUMPS_PER_ZOMBIE_INTERVAL = 5;
    private static final long ZOMBIE_INTERVAL = TimeUnit.MILLISECONDS.toNanos(PUMP_MILLIS * PUMPS_PER_ZOMBIE_INTERVAL);
    private static final long MAX_SAMPLE_AGE = TimeUnit.MILLISECONDS.toNanos(250);
    private static final int MAX_ZOMBIES = 1024;
    private static final int MAX_BODIES = 5;
    private static final int RECORD_BYTES = ZombieSyncBatch.RECORD_BYTES;
    private static final ZombieMessageListener INSTANCE = new ZombieMessageListener();
    private static PeerEvents.Subscription peerSubscription;

    // Capture and send use different workers. Reads for eventual application also use a separate lock.
    private final LinkedHashMap<Short, PendingZombie> pending = new LinkedHashMap<>();
    private final LinkedHashMap<Short, RemoteZombieUpdate> remote = new LinkedHashMap<>();
    private long sendingRoute;
    private long receivedRoute;
    private boolean loggedFirstBatch;

    private ZombieMessageListener() {}

    static synchronized void register() {
        if (peerSubscription != null) return;
        var local = JavaEvents.subscribe(INSTANCE);
        try {
            var source = PeerEvents.sendLatestBytes(SYNC_COMMAND, PUMP_MILLIS, INSTANCE::buildBatches);
            try {
                peerSubscription = PeerEvents.subscribe(INSTANCE);
            } catch (RuntimeException | LinkageError failure) {
                source.close();
                throw failure;
            }
        } catch (RuntimeException | LinkageError failure) {
            local.close();
            throw failure;
        }
    }

    @OnJavaEvent
    public void onLocalZombieUpdate(LocalZombieUpdate update) {
        if (!PeerEvents.isRouteCurrent(update.routeId()) || update.onlineId() == -1
            || !ZombieSyncBatch.finite(update.x(), update.y(), update.z(), update.directionRadians(), update.health())) return;
        synchronized (pending) {
            if (sendingRoute != update.routeId()) {
                pending.clear();
                sendingRoute = update.routeId();
            }
            var existing = pending.get(update.onlineId());
            if (existing == null) {
                long stagger = TimeUnit.MILLISECONDS.toNanos(PUMP_MILLIS * (Short.toUnsignedInt(update.onlineId()) % PUMPS_PER_ZOMBIE_INTERVAL));
                pending.put(update.onlineId(), new PendingZombie(update, update.updatedAtNanos() + stagger));
                if (pending.size() > MAX_ZOMBIES) pending.pollFirstEntry();
            } else {
                existing.update = update;
                existing.unsent = true;
            }
        }
    }

    List<byte[]> buildBatches(PeerEvents.SendTick tick) {
        synchronized (pending) {
            if (sendingRoute != tick.routeId() || pending.isEmpty()) return List.of();
            int bodies = Math.min(MAX_BODIES, tick.maxBodies());
            int bodyBytes = tick.maxBodyBytes() / RECORD_BYTES * RECORD_BYTES;
            if (bodies < 1 || bodyBytes == 0) return List.of();

            long now = tick.nowNanos();
            var batches = new ArrayList<byte[]>(bodies);
            var sent = new ArrayList<PendingZombie>();
            ByteBuffer body = null;
            var entries = pending.values().iterator();
            while (batches.size() < bodies && entries.hasNext()) {
                var zombie = entries.next();
                if (now - zombie.update.updatedAtNanos() > MAX_SAMPLE_AGE) {
                    entries.remove();
                    continue;
                }
                if (!zombie.unsent || now - zombie.nextDue < 0) continue;
                if (body == null) body = ByteBuffer.allocate(bodyBytes);
                ZombieSyncBatch.write(body, zombie.update);
                if (!body.hasRemaining()) {
                    batches.add(body.array());
                    body = null;
                }
                zombie.nextDue = now + ZOMBIE_INTERVAL;
                zombie.unsent = false;
                entries.remove();
                sent.add(zombie);
            }
            for (var zombie : sent) pending.put(zombie.update.onlineId(), zombie);
            if (body != null) batches.add(Arrays.copyOf(body.array(), body.position()));
            return batches;
        }
    }

    @OnPeerMessage(command = SYNC_COMMAND, thread = DeliveryThread.WORKER, allowReordering = true)
    public void onZombieSync(PeerMessage message) {
        if (message.senderOnlineId() == -1 || !PeerEvents.isRouteCurrent(message.routeId())) return;
        var updates = decode(message);
        if (updates.isEmpty()) return;
        synchronized (remote) {
            if (receivedRoute != message.routeId()) {
                remote.clear();
                receivedRoute = message.routeId();
            }
            for (var update : updates) {
                var previous = remote.get(update.onlineId());
                if (previous != null && previous.sequence() >= update.sequence()) continue;
                remote.putLast(update.onlineId(), update);
                if (remote.size() > MAX_ZOMBIES) remote.pollFirstEntry();
            }
        }
        if (!loggedFirstBatch) {
            loggedFirstBatch = true;
            System.out.println("[ApocBR-Peer] Received " + updates.size() + " zombie snapshots from online player "
                + message.senderOnlineId());
        }
    }

    static List<RemoteZombieUpdate> decode(PeerMessage message) {
        return ZombieSyncBatch.decode(message.binaryBody()).stream().map(sample -> new RemoteZombieUpdate(sample.onlineId(),
            sample.x(), sample.y(), sample.z(), sample.directionRadians(), sample.health(), sample.targetPlayerId(),
            sample.animationState(), sample.flags(), message.sequence(), message.receivedAtNanos())).toList();
    }

    /** Returns a fresh snapshot for the current pairing. Callers decide whether to use it in the game. */
    public static RemoteZombieUpdate latestRemoteZombie(short id) {
        synchronized (INSTANCE.remote) {
            var update = INSTANCE.remote.get(id);
            return update != null && System.nanoTime() - update.receivedAtNanos() <= MAX_SAMPLE_AGE
                && PeerEvents.isRouteCurrent(INSTANCE.receivedRoute) ? update : null;
        }
    }

    public record RemoteZombieUpdate(short onlineId, float x, float y, float z, float directionRadians,
                                     float health, short targetPlayerId, byte animationState, byte flags,
                                     long sequence, long receivedAtNanos) {
        public boolean moving() { return ZombieSyncBatch.moving(flags); }
        public boolean dead() { return ZombieSyncBatch.dead(flags); }
    }

    private static final class PendingZombie {
        LocalZombieUpdate update;
        long nextDue;
        boolean unsent = true;

        PendingZombie(LocalZombieUpdate update, long nextDue) {
            this.update = update;
            this.nextDue = nextDue;
        }
    }
}
