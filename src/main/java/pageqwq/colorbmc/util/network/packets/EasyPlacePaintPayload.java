package pageqwq.colorbmc.util.network.packets;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import pageqwq.colorbmc.RGBBlocks;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client → server: "the schematic wants colour {@code color} at this position".
 *
 * <p>Litematica's easy place only produces the correct per-position colour in creative mode, where the
 * client is allowed to put the required (component-carrying) stack into the player's hand and have the
 * server accept it. In survival the block is placed by the server from the player's <em>own</em> concrete
 * stack, so whatever colour that stack happens to carry is what ends up in the world — the client cannot
 * change an inventory item's components on its own.</p>
 *
 * <p>So the client tells the server the intended colour and the server paints the freshly placed block
 * entity. Requests are kept for a few ticks because the packet is sent from the same call that computes
 * the required stack, i.e. slightly <em>before</em> Litematica actually places the block.</p>
 */
public record EasyPlacePaintPayload(long packedPos, int color) implements CustomPacketPayload {

    public static final Type<EasyPlacePaintPayload> TYPE =
        new Type<>(Identifier.fromNamespaceAndPath(RGBBlocks.MOD_ID, "easy_place_paint"));

    public static final StreamCodec<ByteBuf, EasyPlacePaintPayload> STREAM_CODEC = StreamCodec.composite(
        ByteBufCodecs.VAR_LONG, EasyPlacePaintPayload::packedPos,
        ByteBufCodecs.INT, EasyPlacePaintPayload::color,
        EasyPlacePaintPayload::new
    );

    /** How long a request stays valid while waiting for the block to actually appear. */
    private static final int RETRY_TICKS = 20;

    /** Only honour requests close to the requesting player. */
    private static final double MAX_DISTANCE_SQR = 8.0 * 8.0;

    private static final Map<Long, Pending> PENDING = new ConcurrentHashMap<>();

    private record Pending(ServerLevel level, BlockPos origin, int color, int expiryTick) {}

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(EasyPlacePaintPayload payload, ServerPlayNetworking.Context context) {
        ServerPlayer player = context.player();
        MinecraftServer server = player.level().getServer();
        if (server == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }

        long packed = payload.packedPos();
        int color = payload.color();
        BlockPos origin = player.blockPosition();

        server.execute(() -> {
            PENDING.put(packed, new Pending(level, origin, color, server.getTickCount() + RETRY_TICKS));
            apply(packed, server.getTickCount());
        });
    }

    /** Runs every server tick and finishes the requests whose block has shown up in the meantime. */
    public static void tick(MinecraftServer server) {
        if (PENDING.isEmpty()) {
            return;
        }

        int now = server.getTickCount();
        Iterator<Map.Entry<Long, Pending>> iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, Pending> entry = iterator.next();
            // apply() consumes finished requests itself; only stale ones still need dropping here.
            if (!apply(entry.getKey(), now) && now > entry.getValue().expiryTick()) {
                iterator.remove();
            }
        }
    }

    /**
     * The colour requested for exactly this position, without consuming the request.
     *
     * <p>Read while a block entity is being created, so an easy-place block is <em>born</em> with the
     * schematic colour instead of showing the player's stack colour for a moment and being repainted
     * afterwards.</p>
     *
     * @return the requested RGB value, or {@code -1} when there is no pending request
     */
    public static int pendingColorAt(Level level, BlockPos pos) {
        if (level == null || pos == null || level.isClientSide()) {
            return -1;
        }
        Pending pending = PENDING.get(pos.asLong());
        return pending == null ? -1 : pending.color();
    }

    /** @return true when the request is finished (applied, invalid or expired) */
    private static boolean apply(long packed, int now) {
        Pending pending = PENDING.get(packed);
        if (pending == null) {
            return true;
        }
        if (now > pending.expiryTick()) {
            PENDING.remove(packed, pending);
            return true;
        }

        BlockPos pos = BlockPos.of(packed);
        if (!(pending.level().getBlockEntity(pos) instanceof RGBBlockEntity rgb)) {
            return false; // the block has not been placed yet — retry next tick
        }

        if (pos.distSqr(pending.origin()) > MAX_DISTANCE_SQR) {
            PENDING.remove(packed, pending);
            return true;
        }

        if (rgb.getColor() != pending.color()) {
            rgb.setColor(pending.color());
        }
        // Always refresh the block entity data: the placement's own update can go out before the colour is
        // known, and the client needs to end up with the finished colour.
        pending.level().sendBlockUpdated(pos, pending.level().getBlockState(pos),
                pending.level().getBlockState(pos), Block.UPDATE_ALL_IMMEDIATE);

        // Consume the request so the next tick does not broadcast the very same update again.
        PENDING.remove(packed, pending);
        return true;
    }
}