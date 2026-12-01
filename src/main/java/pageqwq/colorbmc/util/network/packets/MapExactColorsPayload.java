package pageqwq.colorbmc.util.network.packets;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import pageqwq.colorbmc.RGBBlocks;

/**
 * Server -> client payload carrying the exact RGB colors for a map's pixels.
 * A zero-length {@code exact} array means "this map has no RGB blocks" (clears the client cache).
 */
public record MapExactColorsPayload(int mapId, int[] exact) implements CustomPacketPayload {

    public static final Type<MapExactColorsPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(RGBBlocks.MOD_ID, "map_exact_colors"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MapExactColorsPayload> STREAM_CODEC = StreamCodec.of(
            (RegistryFriendlyByteBuf buf, MapExactColorsPayload p) -> {
                buf.writeVarInt(p.mapId());
                buf.writeVarInt(p.exact().length);
                for (int v : p.exact()) {
                    buf.writeVarInt(v);
                }
            },
            (RegistryFriendlyByteBuf buf) -> {
                int id = buf.readVarInt();
                int len = buf.readVarInt();
                int[] arr = new int[len];
                for (int i = 0; i < len; i++) {
                    arr[i] = buf.readVarInt();
                }
                return new MapExactColorsPayload(id, arr);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
