package cloud.apocalipse.pz.mods.utils;

import java.nio.ByteBuffer;

import cloud.apocalipse.pz.api.peer.HexCodec;
import cloud.apocalipse.pz.api.peer.LocalPlayerUpdate;
import zombie.core.network.ByteBufferReader;
import zombie.network.fields.character.Prediction;

public class PeerProtocolUtil {
    public static final boolean SUPPORTS_POSITION_SNAPSHOTS = supportsPositionSnapshots();
    
    public static boolean supportsPositionSnapshots() {
        try {
            LocalPlayerUpdate.class.getMethod("sendPlayerPosition");
            return true;
        } catch (NoSuchMethodException olderAgent) {
            return false;
        }
    }

    public static byte[] decodeHex(String payload) {
        if (payload == null || (payload.length() != 52 && payload.length() != 68)) return null;
        try {
            return HexCodec.unpackBytes(payload);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public static Prediction decodePrediction(byte[] bytes) {
        // Prediction.write uses 26 bytes, plus 8 when a pathfinding goal is included.
        if (bytes == null || (bytes.length != 26 && bytes.length != 34)) return null;
        int type = Byte.toUnsignedInt(bytes[0]);
        if (type > 2 || bytes.length != (type == 2 ? 34 : 26)) return null;
        var prediction = new Prediction();
        prediction.parse(new ByteBufferReader(ByteBuffer.wrap(bytes)), null);
        return prediction;
    }
}
