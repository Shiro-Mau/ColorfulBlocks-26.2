package pageqwq.colorbmc.util.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import pageqwq.colorbmc.map.MapExactColorCache;
import pageqwq.colorbmc.util.network.packets.EasyPlacePaintPayload;
import pageqwq.colorbmc.util.network.packets.MapExactColorsPayload;
import pageqwq.colorbmc.util.network.packets.PaintBucketSyncPayload;

public class NetworkHandler {
    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(
                PaintBucketSyncPayload.TYPE,
                PaintBucketSyncPayload.STREAM_CODEC
        );

        // Easy-place colour: the client knows the schematic colour for each position, but in survival
        // the block is placed server-side from the player's own stack, so the server has to paint it.
        PayloadTypeRegistry.serverboundPlay().register(
                EasyPlacePaintPayload.TYPE,
                EasyPlacePaintPayload.STREAM_CODEC
        );

        // Exact map colors are sent server -> client; both sides need the codec.
        PayloadTypeRegistry.clientboundPlay().register(
                MapExactColorsPayload.TYPE,
                MapExactColorsPayload.STREAM_CODEC
        );

        ServerPlayNetworking.registerGlobalReceiver(PaintBucketSyncPayload.TYPE, PaintBucketSyncPayload::handle);
        ServerPlayNetworking.registerGlobalReceiver(EasyPlacePaintPayload.TYPE, EasyPlacePaintPayload::handle);
        ServerTickEvents.END_SERVER_TICK.register(EasyPlacePaintPayload::tick);
    }

    /** Must be called from the client entrypoint only. */
    public static void registerClient() {
        ClientPlayNetworking.registerGlobalReceiver(MapExactColorsPayload.TYPE, (payload, context) -> {
            try {
                // An empty array means "the server manages this map and it has no RGB blocks". The id is
                // still recorded as server-managed, so the client will not fall back to its own world scan.
                MapExactColorCache.acceptFromServer(payload.mapId(), payload.exact());
            } catch (Throwable t) {
                MapExactColorCache.DBG.error("[MapExact] RECEIVER error mapId={}", payload.mapId(), t);
            }
        });
    }
}
