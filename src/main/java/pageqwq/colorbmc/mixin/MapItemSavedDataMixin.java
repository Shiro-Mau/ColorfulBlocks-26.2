package pageqwq.colorbmc.mixin;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import pageqwq.colorbmc.map.MapExactColorCache;
import pageqwq.colorbmc.util.network.packets.MapExactColorsPayload;

/**
 * When vanilla sends a map's data to a player who is carrying it, also send our exact-color array (if that
 * player has not received this revision yet) so the client can render RGB blocks precisely.
 *
 * <p>Locked maps are skipped: a locked map must stay exactly as it was locked, so its exact colors are
 * never recomputed or re-sent.</p>
 */
@Mixin(MapItemSavedData.class)
public class MapItemSavedDataMixin {

    @Inject(method = "tickCarriedBy", at = @At("TAIL"))
    private void rgbblocks$onTickCarriedBy(Player player, ItemStack stack, ItemFrame itemFrame, CallbackInfo ci) {
        try {
            MapItemSavedData self = (MapItemSavedData) (Object) this;
            // Locked maps are handled like any other here: their colors are frozen server-side, so sending
            // them never changes the map — it only makes sure a client that has no cache yet (fresh join)
            // does not show the blocks as plain white.

            MapExactColorCache.Entry entry = MapExactColorCache.serverEntry(self);
            if (entry == null) {
                return;
            }
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return;
            }

            MapId mapId = stack.get(DataComponents.MAP_ID);
            if (mapId == null) {
                return;
            }

            if (!MapExactColorCache.needsSend(serverPlayer.getUUID(), self, entry.exactHash())) {
                return; // this player already has this revision
            }

            int[] exact = entry.exact();
            boolean any = false;
            for (int value : exact) {
                if (value != 0) {
                    any = true;
                    break;
                }
            }
            ServerPlayNetworking.send(serverPlayer, new MapExactColorsPayload(mapId.id(), any ? exact : new int[0]));
        } catch (Throwable e) {
            MapExactColorCache.DBG.error("[MapExact] tickCarriedBy failed", e);
        }
    }
}