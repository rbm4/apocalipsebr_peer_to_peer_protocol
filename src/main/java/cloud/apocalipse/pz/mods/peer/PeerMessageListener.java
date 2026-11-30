package cloud.apocalipse.pz.mods.peer;

import cloud.apocalipse.pz.api.peer.DeliveryThread;
import cloud.apocalipse.pz.api.peer.HexCodec;
import cloud.apocalipse.pz.api.peer.LocalPlayerUpdate;
import cloud.apocalipse.pz.api.peer.OnLocalPlayerUpdate;
import cloud.apocalipse.pz.api.peer.OnPeerMessage;
import cloud.apocalipse.pz.api.peer.PeerEvents;
import cloud.apocalipse.pz.api.peer.PeerMessage;
import java.nio.ByteBuffer;
import zombie.core.network.ByteBufferReader;
import zombie.network.fields.character.Prediction;

public final class PeerMessageListener {
    private static final PeerMessageListener INSTANCE = new PeerMessageListener();
    private static final boolean SUPPORTS_POSITION_SNAPSHOTS = supportsPositionSnapshots();
    private static PeerEvents.Subscription subscription;
    private boolean receivedFirstPosition;
    private boolean receivedFirstLocalUpdate;

    private PeerMessageListener() {}

    static synchronized void register() {
        if (subscription == null) subscription = PeerEvents.subscribe(INSTANCE);
    }

    @OnLocalPlayerUpdate
    public void onLocalPlayerUpdate(LocalPlayerUpdate update) {
        if (SUPPORTS_POSITION_SNAPSHOTS) update.sendPlayerPosition();
        else update.sendPrediction("player.positionV1");
        if (receivedFirstLocalUpdate) return;
        receivedFirstLocalUpdate = true;
        System.out.println("[ApocBR-Peer] Java listener received local player update for online player "
            + update.onlineId() + " on " + Thread.currentThread().getName());
    }

    private static boolean supportsPositionSnapshots() {
        try {
            LocalPlayerUpdate.class.getMethod("sendPlayerPosition");
            return true;
        } catch (NoSuchMethodException olderAgent) {
            return false;
        }
    }

    @OnPeerMessage(command = "player.positionV1", thread = DeliveryThread.WORKER)
    public void onPosition(PeerMessage message) {
        byte[] body = message.binaryBody();
        var prediction = decodePrediction(body == null ? decodeHex(message.payload()) : body);
        if (prediction == null || !PeerEvents.applyRemotePrediction(message, prediction)) return;
        if (receivedFirstPosition) return;
        receivedFirstPosition = true;
        System.out.println("[ApocBR-Peer] Java listener accepted " + message.command()
            + " for online player " + message.senderOnlineId() + " on " + Thread.currentThread().getName());
    }

    private static byte[] decodeHex(String payload) {
        if (payload == null || (payload.length() != 52 && payload.length() != 68)) return null;
        try {
            return HexCodec.unpackBytes(payload);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static Prediction decodePrediction(byte[] bytes) {
        // Prediction.write uses 26 bytes, plus 8 when a pathfinding goal is included.
        if (bytes == null || (bytes.length != 26 && bytes.length != 34)) return null;
        int type = Byte.toUnsignedInt(bytes[0]);
        if (type > 2 || bytes.length != (type == 2 ? 34 : 26)) return null;
        var prediction = new Prediction();
        prediction.parse(new ByteBufferReader(ByteBuffer.wrap(bytes)), null);
        return prediction;
    }
}
