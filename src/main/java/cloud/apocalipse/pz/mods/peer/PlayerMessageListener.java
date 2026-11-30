package cloud.apocalipse.pz.mods.peer;

import cloud.apocalipse.pz.api.peer.DeliveryThread;
import cloud.apocalipse.pz.api.peer.HexCodec;
import cloud.apocalipse.pz.api.peer.LocalPlayerUpdate;
import cloud.apocalipse.pz.api.peer.OnLocalPlayerUpdate;
import cloud.apocalipse.pz.api.peer.OnPeerMessage;
import cloud.apocalipse.pz.api.peer.PeerEvents;
import cloud.apocalipse.pz.api.peer.PeerMessage;
import cloud.apocalipse.pz.mods.utils.PeerProtocolUtil;

import java.nio.ByteBuffer;
import zombie.core.network.ByteBufferReader;
import zombie.network.fields.character.Prediction;

public final class PlayerMessageListener {
    private static final PlayerMessageListener INSTANCE = new PlayerMessageListener();
    private static PeerEvents.Subscription subscription;
    private boolean receivedFirstPosition;
    private boolean receivedFirstLocalUpdate;

    private PlayerMessageListener() {}

    static synchronized void register() {
        if (subscription == null) subscription = PeerEvents.subscribe(INSTANCE);
    }

    @OnLocalPlayerUpdate
    public void onLocalPlayerUpdate(LocalPlayerUpdate update) {
        if (PeerProtocolUtil.SUPPORTS_POSITION_SNAPSHOTS) update.sendPlayerPosition();
        else update.sendPrediction("player.positionV1");
        if (receivedFirstLocalUpdate) return;
        receivedFirstLocalUpdate = true;
        System.out.println("[ApocBR-Peer] Java listener received local player update for online player "
            + update.onlineId() + " on " + Thread.currentThread().getName());
    }

    @OnPeerMessage(command = "player.positionV1", thread = DeliveryThread.WORKER)
    public void onPosition(PeerMessage message) {
        byte[] body = message.binaryBody();
        var prediction = PeerProtocolUtil.decodePrediction(body == null ? PeerProtocolUtil.decodeHex(message.payload()) : body);
        if (prediction == null || !PeerEvents.applyRemotePrediction(message, prediction)) return;
        if (receivedFirstPosition) return;
        receivedFirstPosition = true;
        System.out.println("[ApocBR-Peer] Java listener accepted " + message.command()
            + " for online player " + message.senderOnlineId() + " on " + Thread.currentThread().getName());
    }

    
}
