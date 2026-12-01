package pageqwq.colorbmc.server;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;

import pageqwq.colorbmc.map.ExactColorComputer;
import pageqwq.colorbmc.map.MapExactColorCache;
import pageqwq.colorbmc.util.network.packets.MapExactColorsPayload;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Proactively keeps every map a player can see in sync with its exact RGB colors. Vanilla only
 * re-computes map data for maps it is actively "carrying" this tick, so on a fresh world load (or for
 * maps sitting in item frames whose chunk is not yet loaded) our exact colors would never be computed
 * and the map would stay on vanilla approximate colors ("重进游戏掉色"). This ticker computes and
 * pushes exact colors for all of a player's maps on a fixed cadence — and runs on the very first
 * server tick — so the colors are always correct regardless of vanilla's update scheduling.
 *
 * <p>Locked maps are skipped entirely: a locked map is frozen, so recomputing from the live world would
 * visibly modify a map the player explicitly locked.</p>
 */
public final class ServerMapSync {

    /**
     * Minimum ticks between two region scans of the <em>same</em> map, even across different players.
     *
     * <p>A scan walks 16384 columns and may force-load the map's whole chunk region, so the cheapest way
     * to bound this mod's server cost is to make one map cost at most one scan per window. Ten seconds is
     * short enough that a freshly built or repainted map still appears promptly (repaints do not even go
     * through this path — they are folded in via {@code applyRecolors}).</p>
     */
    private static final int SCAN_COOLDOWN_TICKS = 200;

    private ServerMapSync() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ServerMapSync::tick);
    }

    private static void tick(MinecraftServer server) {
        int tick = server.getTickCount();
        // Push immediately for the first few ticks after a (re)load so a freshly-joined player gets the
        // exact colors without waiting ~2s for the steady-state 40-tick cadence. After tick 10 we fall
        // back to syncing every 40 ticks.
        if (tick > 10 && (tick & 39) != 0) {
            return;
        }

        // Forget players who are no longer online: their client cache died with their session, so keeping
        // the record would make them miss the colors until the map happened to change again.
        if (!MapExactColorCache.SERVER_SENT.isEmpty()) {
            Set<java.util.UUID> online = new HashSet<>();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                online.add(player.getUUID());
            }
            MapExactColorCache.SERVER_SENT.keySet().retainAll(online);
        }

        // One scan budget per pass, shared by all players: several players seeing the same wall of maps
        // must not each be allowed to force-load the whole thing.
        scansLeft = MAX_SCANS_PER_PASS;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            syncFor(server, player, player.level());
        }
    }

    /** Dimensions already reported as "player is not in the map's dimension", to keep the log readable. */
    private static final Set<String> DIM_NOTED = new HashSet<>();

    /**
     * Scans left for the current pass, reset at the start of every pass.
     *
     * <p>A scan can force-load the map's whole chunk region, so the number of scans in one pass has to be
     * capped independently of the per-map cooldown: without it, a pass that meets many never-yet-scanned
     * maps (a wall of map paintings, a fresh world, a cache dropped by a reload) force-loads them all in a
     * single tick and the server stalls. Leftover maps are simply picked up by later passes, which is fine
     * because the colors are cached per map once computed.</p>
     */
    private static final int MAX_SCANS_PER_PASS = 8;
    private static int scansLeft;

    private static void syncFor(MinecraftServer server, ServerPlayer player, ServerLevel level) {
        if (level == null || player.isSpectator()) {
            return;
        }
        Set<Integer> ids = new HashSet<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            addIfMap(inv.getItem(i), ids);
        }
        AABB area = player.getBoundingBox().inflate(128.0);
        for (ItemFrame frame : level.getEntitiesOfClass(ItemFrame.class, area)) {
            if (frame.hasFramedMap()) {
                MapId m = frame.getFramedMapId(frame.getItem());
                if (m != null) {
                    ids.add(m.id());
                }
            }
        }
        for (int id : ids) {
            MapId mapId = new MapId(id);
            MapItemSavedData data = MapItem.getSavedData(mapId, level);
            if (data == null) {
                continue;
            }

            // THE map always shows the dimension it was created in — vanilla re-scans a map only in that
            // very dimension (see MapItem.update). The map data itself lives in the server-wide storage, so
            // looking it up through the player's level succeeds even when the player is somewhere else
            // entirely; scanning the *player's* world for such a map found nothing, and that empty result is
            // pushed as "this map has no RGB blocks", which ERASES the colors the client already had. That
            // is exactly why a map showed plain white for everyone who was not standing in the map's
            // dimension (while whoever made the art, being there, saw it correctly).
            ServerLevel mapLevel = server.getLevel(data.dimension);
            if (mapLevel == null) {
                continue; // that dimension is not loaded -> nothing we could scan
            }
            if (mapLevel != level) {
                String note = data.dimension + "|" + player.level().dimension();
                if (DIM_NOTED.add(note)) {
                    MapExactColorCache.DBG.info(
                            "[MapExact] SERVER mapId={} belongs to {} but {} is in {} — scanning the map's own dimension",
                            id, data.dimension.identifier(), player.getName().getString(),
                            level.dimension().identifier());
                }
            }

            // NOTE: locked maps are still synced on purpose — otherwise a client whose cache is empty (first
            // join, or after the client restarted) would show them as plain white. What keeps a locked map
            // frozen is the snapshot below, not skipping the sync.
            // The key carries the map's own dimension, not the dimension of whoever happened to trigger the
            // scan: a snapshot captured from the wrong world (see above) used to be stored under the wrong
            // key, persisted to disk, and then replayed as that map's "frozen" picture forever.
            String snapshotKey = data.dimension + "#" + id;
            byte[] colors = data.colors;
            if (data.locked) {
                int[] frozen = MapExactColorCache.LOCKED_SNAPSHOT.get(snapshotKey);
                if (frozen != null) {
                    // Re-use the picture captured when the map was locked; never recompute it from the world.
                    MapExactColorCache.Entry current = MapExactColorCache.serverEntry(data);
                    if (current == null || current.exact() != frozen) {
                        MapExactColorCache.putServer(data, frozen, colors != null ? java.util.Arrays.hashCode(colors) : 0);
                    }
                    sendIfNeeded(player, data, id, MapExactColorCache.serverEntry(data));
                    continue;
                }
            }

            // Performance gate: the expensive 128x128 region scan only runs when the map's vanilla
            // terrain colors actually change. For a static build this is almost always false, so the
            // periodic sync is effectively free (just one hash compare per map).
            MapExactColorCache.Entry entry = MapExactColorCache.serverEntry(data);
            if (entry != null && colors != null && entry.colorsHash() == java.util.Arrays.hashCode(colors)) {
                // Terrain unchanged, but a block may have been repainted (which changes no block state and
                // therefore never triggers vanilla's own re-scan). Fold those in before sending.
                applyRecolors(mapLevel, data, entry);
                // Still make sure THIS player received the cached colors.
                sendIfNeeded(player, data, id, MapExactColorCache.serverEntry(data));
                continue;
            }

            // Second performance gate: never scan the same map twice inside the cooldown, whatever the
            // reason the caches above missed. Without this, a map whose scan keeps failing (region not
            // fully loaded) or whose colors keep changing was rescanned — and its whole region
            // force-loaded — for *every* player, on *every* pass. The cooldown is stamped even when the
            // scan gives up, which is what makes a persistently failing map cheap instead of expensive.
            int now = server.getTickCount();
            Integer lastScan = MapExactColorCache.SERVER_LAST_SCAN.get(data);
            if (lastScan != null && now - lastScan < SCAN_COOLDOWN_TICKS) {
                continue;
            }
            if (scansLeft <= 0) {
                continue; // this pass already spent its budget; later passes continue where this one stopped
            }
            scansLeft--;
            MapExactColorCache.SERVER_LAST_SCAN.put(data, now);

            int[] exact = ExactColorComputer.computeAndCache(mapLevel, data);
            if (exact == null) {
                // The map's region is not fully loaded yet -> skip this pass; the next pass after the
                // cooldown will compute and send it. We deliberately do NOT send an empty packet, which
                // would wrongly clear the client's cached exact colors.
                continue;
            }
            if (data.locked) {
                // Remember this picture: from now on the locked map keeps showing exactly this, even after
                // the game is restarted (LockedMapColorStore writes it into the world folder).
                MapExactColorCache.LOCKED_SNAPSHOT.put(snapshotKey, exact);
                LockedMapColorStore.save();
            }
            sendIfNeeded(player, data, id, MapExactColorCache.serverEntry(data));
        }
    }

    /**
     * Folds block recolours (paint bucket / easy place) into an already cached exact-color array.
     *
     * <p>Those changes alter no block state, so vanilla never re-scans the map for them and our cached
     * entry would otherwise stay stale. Positions belonging to other maps are left in place for their own
     * turn.</p>
     */
    private static void applyRecolors(net.minecraft.world.level.Level level, MapItemSavedData data,
                                      MapExactColorCache.Entry entry) {
        Map<Long, Integer> pending = MapExactColorCache.RECOLORED.get(String.valueOf(level.dimension()));
        if (pending == null || pending.isEmpty()) {
            return;
        }

        int[] exact = entry.exact();
        boolean changed = false;
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, Integer> recolour = iterator.next();
            BlockPos pos = BlockPos.of(recolour.getKey());
            int index = ExactColorComputer.pixelIndex(data, pos.getX(), pos.getZ());
            if (index < 0) {
                continue; // belongs to a different map
            }
            int argb = 0xFF000000 | (recolour.getValue() & 0xFFFFFF);
            if (exact[index] != argb) {
                exact[index] = argb;
                changed = true;
            }
            iterator.remove();
        }

        if (changed) {
            // Re-register so the revision hash changes and the new colors are actually sent.
            MapExactColorCache.putServer(data, exact, entry.colorsHash());
        }
    }

    private static void sendIfNeeded(ServerPlayer player, MapItemSavedData data, int id,
                                     MapExactColorCache.Entry entry) {
        if (entry == null || !MapExactColorCache.needsSend(player.getUUID(), data, entry.exactHash())) {
            return; // nothing computed yet, or this player already has this revision
        }
        int[] exact = entry.exact();
        boolean any = false;
        for (int value : exact) {
            if (value != 0) {
                any = true;
                break;
            }
        }
        ServerPlayNetworking.send(player, new MapExactColorsPayload(id, any ? exact : new int[0]));
        // Logged uncapped on purpose: a send only happens when a map's exact colors actually change (or a
        // player has not received them yet), so the volume is naturally small — and this line is the one
        // that tells us whether "the map did not update" is a server-side push problem or a client side one.
        // playerDim vs mapDim settles the dimension question from the log alone.
        MapExactColorCache.DBG.info("[MapExact] SERVER send mapId={} rgbPixels={} locked={} mapDim={} player={} playerDim={}",
                id, any ? java.util.Arrays.stream(exact).filter(v -> v != 0).count() : 0, data.locked,
                data.dimension.identifier(), player.getName().getString(), player.level().dimension().identifier());
    }

    private static void addIfMap(ItemStack stack, Set<Integer> ids) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        MapId m = stack.get(DataComponents.MAP_ID);
        if (m != null) {
            ids.add(m.id());
        }
    }
}