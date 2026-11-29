package cloud.apocalipse.pz.mods.peer;

import cloud.apocalipse.pz.api.peer.DeliveryThread;
import cloud.apocalipse.pz.api.peer.OnPeerMessage;
import cloud.apocalipse.pz.api.peer.PeerEvents;
import cloud.apocalipse.pz.api.peer.PeerMessage;

public final class PeerMessageListener {
    private static final PeerMessageListener INSTANCE = new PeerMessageListener();
    private static PeerEvents.Subscription subscription;
    private boolean receivedFirstPosition;

    private PeerMessageListener() {}

    static synchronized void register() {
        if (subscription == null) subscription = PeerEvents.subscribe(INSTANCE);
    }

    @OnPeerMessage(command = "player.positionV1", thread = DeliveryThread.WORKER)
    public void onPosition(PeerMessage message) {
        if (receivedFirstPosition) return;
        receivedFirstPosition = true;
        System.out.println("[ApocBR-Peer] Java listener received " + message.command()
            + " for online player " + message.senderOnlineId() + " on " + Thread.currentThread().getName());
    }
}
