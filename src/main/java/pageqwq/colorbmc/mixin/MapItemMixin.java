package pageqwq.colorbmc.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.item.MapItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import pageqwq.colorbmc.map.ExactColorComputer;
import pageqwq.colorbmc.map.MapExactColorCache;

/**
 * On the server, after vanilla fills {@code MapItemSavedData.colors[]} for a map, compute the exact RGB
 * color of every pixel that is one of our RGB blocks and cache it. The result is later synced to clients
 * via {@link MapItemSavedDataMixin} / {@code ServerMapSync}.
 *
 * <p>Locked maps are skipped — vanilla never updates their colors either, and they must stay frozen.</p>
 */
@Mixin(MapItem.class)
public class MapItemMixin {

    @Inject(method = "update", at = @At("TAIL"))
    private void rgbblocks$onUpdate(Level level, Entity entity, MapItemSavedData data, CallbackInfo ci) {
        if (level == null || level.isClientSide() || data.locked) {
            return; // server side only, and never for locked maps
        }
        try {
            // Throttle to roughly once per second per map to bound cost.
            Long lastTick = MapExactColorCache.SERVER_LAST_TICK.get(data);
            long now = level.getServer() != null ? level.getServer().getTickCount() : 0L;
            if (lastTick != null && now - lastTick < 20L) {
                return;
            }
            MapExactColorCache.SERVER_LAST_TICK.put(data, now);

            byte[] colors = data.colors;
            if (colors == null) {
                return;
            }
            int cur = java.util.Arrays.hashCode(colors);
            MapExactColorCache.Entry entry = MapExactColorCache.serverEntry(data);
            if (entry != null && entry.colorsHash() == cur) {
                return; // terrain unchanged, keep cached exact colors
            }

            // null => the region is not loaded on the server yet; the next pass will pick it up.
            ExactColorComputer.computeAndCache(level, data);
        } catch (Throwable e) {
            MapExactColorCache.DBG.error("[MapExact] onUpdate failed", e);
        }
    }
}