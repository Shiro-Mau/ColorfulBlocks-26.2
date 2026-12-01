package pageqwq.colorbmc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import pageqwq.colorbmc.client.ClientPlayHelperImpl;
import pageqwq.colorbmc.client.colorhandlers.RGBBlockColor;
import pageqwq.colorbmc.map.MapExactColorCache;
import pageqwq.colorbmc.util.ClientProxy;
import pageqwq.colorbmc.util.network.NetworkHandler;
import pageqwq.colorbmc.util.registries.BlockRegistry;

import java.util.ArrayList;
import java.util.List;

public class RGBBlocksClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientProxy.clientPlayHelper = new ClientPlayHelperImpl();

        NetworkHandler.registerClient();

        // 注册方块颜色
        BlockColorRegistry.register(
            List.of(new RGBBlockColor()),
            BlockRegistry.ALL_BLOCKS.toArray(new net.minecraft.world.level.block.Block[0])
        );

        // Exact map colors arrive asynchronously, but vanilla only rebuilds a map texture on its own dirty
        // tracking — which our packets take no part in. Without this, a map already on screen kept showing
        // the old picture until the world was reloaded ("只有退存档再进才会更新"). Rebuilding just the maps
        // whose colors changed is cheap and makes the update appear while playing.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Screens requested by the paint bucket are opened from here instead of from the item-use path; see
            // ClientPlayHelperImpl for why that crashed the client on 26.2.
            ClientPlayHelperImpl.openPendingScreen();

            if (MapExactColorCache.CLIENT_PENDING_REPAINT.isEmpty() || client.level == null) {
                return;
            }
            MapTextureManager manager = client.getMapTextureManager();
            if (manager == null) {
                return;
            }
            List<Integer> rebuilt = new ArrayList<>();
            for (int id : MapExactColorCache.CLIENT_PENDING_REPAINT) {
                MapId mapId = new MapId(id);
                MapItemSavedData data = MapItem.getSavedData(mapId, client.level);
                if (data == null) {
                    continue; // not resolvable yet; try again on a later tick
                }
                try {
                    manager.prepareMapTexture(mapId, data);
                    rebuilt.add(id);
                } catch (Throwable ignored) {
                    // Never let a rendering refresh break the client tick.
                }
            }
            for (int id : rebuilt) {
                MapExactColorCache.CLIENT_PENDING_REPAINT.remove(id);
            }
        });
    }
}