package pageqwq.colorbmc.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Single source of truth for the exact (true RGB) map colors.
 *
 * <p>Redesigned pipeline — one value per map instead of several parallel caches:</p>
 * <ol>
 *   <li><b>Server computes</b> the exact colors of a map once per revision (gated by the hash of vanilla's
 *       own {@code colors}, so it only re-runs when the map actually changes) and stores them together with
 *       both hashes in {@link #SERVER}.</li>
 *   <li><b>Server pushes</b> the array to every player who has not received that revision yet
 *       ({@link #needsSend}) — per player, because a single global "sent" flag meant everybody after the
 *       first player never received the colors at all and fell back to a local scan that renders
 *       differently.</li>
 *   <li><b>Client stores</b> it in {@link #CLIENT_EXACT} and remembers that this map is server-managed in
 *       {@link #CLIENT_AUTHORITATIVE}. A server-managed map never uses the local world scan again — not
 *       even when the server reports "no RGB blocks" — because mixing the two sources is exactly what made
 *       some maps in a row of frames look different from their neighbours.</li>
 * </ol>
 *
 * <p>Locked maps never enter this pipeline at all: a locked map must stay exactly as it was locked.</p>
 */
public final class MapExactColorCache {

    public static final Logger DBG = LoggerFactory.getLogger("MapExactDebug");

    /** Server: the computed exact colors of one map, plus the hashes used to gate recomputation/sending. */
    public record Entry(int[] exact, int colorsHash, int exactHash) {
    }

    public static final Map<MapItemSavedData, Entry> SERVER = new WeakHashMap<>();

    /** Server: map data -> the server tick it was last scanned on (throttling). */
    public static final Map<MapItemSavedData, Long> SERVER_LAST_TICK = new WeakHashMap<>();

    /**
     * Server: map data -> the server tick its region was last <em>looked at</em>, successful or not.
     *
     * <p>{@link #SERVER_LAST_TICK} only records vanilla's own update path, so it did nothing to bound the
     * proactive sweep in {@code ServerMapSync}: a map whose scan kept returning {@code null} (region not
     * fully loaded) or whose {@code colors} array kept changing was re-scanned — and its whole region
     * force-loaded — on every sync pass, for every player. This stamp gates that sweep so one map costs at
     * most one scan per cooldown window, no matter how many players can see it.</p>
     */
    public static final Map<MapItemSavedData, Integer> SERVER_LAST_SCAN = new WeakHashMap<>();

    /**
     * Server, per player: which exact-color revision that player already has.
     *
     * <p>Keyed by player first so a new player (or someone rejoining a dedicated server) still receives
     * everything, which a single global per-map flag could never do.</p>
     */
    public static final Map<UUID, Map<MapItemSavedData, Integer>> SERVER_SENT = new HashMap<>();

    /**
     * Client: exact colors per map id, exactly as the server sent them.
     *
     * <p>Must be a strong map, NOT a {@code WeakHashMap} keyed by Integer: for ids outside the Integer
     * cache the boxed id has no other strong reference, so entries silently vanished on GC (which reliably
     * happens on a world (re)load) and the precise colors disappeared ("掉色").</p>
     *
     * <p>This is the only source the renderer trusts. Nothing is ever guessed locally: a map the server has
     * not sent is simply left to vanilla, which keeps a missed update obvious (the blocks show their plain
     * block map color, i.e. white) instead of hiding behind a plausible-looking approximation.</p>
     */
    public static final Map<Integer, int[]> CLIENT_EXACT = new HashMap<>();

    /**
     * Client: map ids whose texture must be rebuilt because the pushed colors changed.
     *
     * <p>Vanilla rebuilds a map texture only on its own dirty tracking, which our pushes take no part in,
     * so a map already on screen would keep showing the old picture until the world was reloaded. The
     * client tick drains this set and rebuilds exactly those maps.</p>
     */
    public static final Set<Integer> CLIENT_PENDING_REPAINT = new HashSet<>();

    /**
     * Server: the frozen exact colors of every <em>locked</em> map, keyed by "dimension#mapId".
     *
     * <p>A locked map must stay exactly as it was locked. The server-side entry map is keyed by the
     * {@link MapItemSavedData} instance and therefore disappears whenever the world is reloaded, which used
     * to make locked maps silently repaint themselves from the current world on every re-entry. This
     * snapshot outlives world reloads (it lives as long as the game process), so the locked picture is
     * re-used instead of being recomputed.</p>
     */
    public static final Map<String, int[]> LOCKED_SNAPSHOT = new HashMap<>();

    /**
     * Server: block positions whose colour was just changed without any block state change (painting an
     * existing block, or easy place repainting it), keyed by dimension then packed position.
     *
     * <p>Vanilla only re-scans a map when block <em>states</em> change, so a pure recolour would never reach
     * the map. These entries are folded straight into the cached pixel array instead.</p>
     */
    public static final Map<String, Map<Long, Integer>> RECOLORED = new HashMap<>();

    private MapExactColorCache() {
    }

    /** Records an immediate recolour so the map pipelines pick it up without a world re-scan. */
    public static void noteRecolor(Level level, BlockPos pos, int color) {
        if (level == null || pos == null || level.isClientSide()) {
            return;
        }
        RECOLORED.computeIfAbsent(String.valueOf(level.dimension()), key -> new HashMap<>())
                .put(pos.asLong(), color & 0xFFFFFF);
    }

    // --- server side ------------------------------------------------------------------------------

    public static void putServer(MapItemSavedData data, int[] exact, int colorsHash) {
        SERVER.put(data, new Entry(exact, colorsHash, Arrays.hashCode(exact)));
    }

    public static Entry serverEntry(MapItemSavedData data) {
        return SERVER.get(data);
    }

    /**
     * @return {@code true} when this player still needs this revision of the map's colors
     */
    public static boolean needsSend(UUID player, MapItemSavedData data, int exactHash) {
        Map<MapItemSavedData, Integer> perPlayer =
                SERVER_SENT.computeIfAbsent(player, key -> new WeakHashMap<>());
        Integer previous = perPlayer.get(data);
        if (previous != null && previous == exactHash) {
            return false;
        }
        perPlayer.put(data, exactHash);
        return true;
    }

    // --- client side ------------------------------------------------------------------------------

    /**
     * Applies a pushed revision. An empty array means "this map has no RGB blocks"; the cached colors are
     * then dropped so the map is rendered by vanilla. The map is queued for a texture rebuild either way.
     */
    public static void acceptFromServer(int mapId, int[] exactOrEmpty) {
        if (exactOrEmpty.length == 0) {
            CLIENT_EXACT.remove(mapId);
        } else {
            CLIENT_EXACT.put(mapId, exactOrEmpty);
        }
        CLIENT_PENDING_REPAINT.add(mapId);
    }
}