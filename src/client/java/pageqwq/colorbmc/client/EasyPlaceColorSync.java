package pageqwq.colorbmc.client;

import fi.dy.masa.litematica.world.SchematicWorldHandler;
import fi.dy.masa.litematica.world.WorldSchematic;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;
import pageqwq.colorbmc.util.network.packets.EasyPlacePaintPayload;

import java.util.HashMap;
import java.util.Map;

/**
 * Client side helper that tells the server which colour the schematic wants at a position.
 *
 * <p>In creative mode easy place works on its own, because the client may put the required
 * (component-carrying) stack into the player's hand and the server accepts it. In survival the block is
 * placed by the server from the player's own concrete stack, so the colour of that one stack is what
 * ends up in the world and the client cannot change an inventory item's components by itself. The
 * position is therefore resolved here (the client is the only side that knows the schematic) and the
 * colour is handed to the server, which repaints the placed block entity.</p>
 */
public final class EasyPlaceColorSync {

    /** Minimum game ticks between two requests for the very same position. */
    private static final long THROTTLE_TICKS = 10;

    private static final Map<Long, Long> LAST_SENT = new HashMap<>();

    private EasyPlaceColorSync() {
    }

    /** Looks up the schematic colour at {@code pos} and asks the server to paint it. */
    public static void request(BlockPos pos) {
        try {
            int color = colorAt(pos);
            if (color != -1) {
                send(pos, color);
            }
        } catch (Throwable ignored) {
            // Never interfere with the interaction that triggered this.
        }
    }

    /** @return the schematic colour at {@code pos}, or {@code -1} when there is none */
    public static int colorAt(BlockPos pos) {
        WorldSchematic schematic = SchematicWorldHandler.getSchematicWorld();
        if (schematic == null) {
            return -1;
        }
        BlockEntity be = schematic.getBlockEntity(pos);
        if (be instanceof RGBBlockEntity rgb && rgb.getColor() != -1) {
            return rgb.getColor();
        }
        return -1;
    }

    /**
     * Paints the client's own (predicted) block entity right away.
     *
     * <p>The client predicts a block placement locally using the stack it is holding, so the new block
     * would first show the colour of that stack and only switch to the schematic colour once the server's
     * block entity data arrives a moment later. Colouring the predicted block entity in the same frame
     * removes that visible delay; the server's data simply confirms the same colour afterwards.</p>
     */
    public static void applyLocally(BlockPos pos) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                return;
            }
            int color = colorAt(pos);
            if (color == -1) {
                return;
            }
            if (mc.level.getBlockEntity(pos) instanceof RGBBlockEntity rgb && rgb.getColor() != color) {
                rgb.setColor(color);
            }
        } catch (Throwable ignored) {
            // Never interfere with rendering or the interaction itself.
        }
    }

    /** Sends the colour to the server, which paints the block as it is placed. */
    public static void send(BlockPos pos, int color) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getConnection() == null) {
            return;
        }
        if (!ClientPlayNetworking.canSend(EasyPlacePaintPayload.TYPE)) {
            return;
        }

        long packed = pos.asLong();
        long now = mc.level.getGameTime();
        Long last = LAST_SENT.get(packed);
        if (last != null && now - last < THROTTLE_TICKS) {
            return;
        }
        if (LAST_SENT.size() > 512) {
            LAST_SENT.clear();
        }
        LAST_SENT.put(packed, now);

        ClientPlayNetworking.send(new EasyPlacePaintPayload(packed, color));
    }
}