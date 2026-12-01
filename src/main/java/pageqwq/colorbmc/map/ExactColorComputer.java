package pageqwq.colorbmc.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import pageqwq.colorbmc.block.RGBBlock;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;

/**
 * Shared server-side logic that computes the exact (true RGB) color of every pixel of a map by
 * scanning the block entities in the map's region. Used both by the {@code MapItem.update} hook and
 * by the proactive {@code ServerMapSync} ticker so exact colors are always computed for every map a
 * player can see — not only for maps vanilla happens to "carry" this tick.
 */
public final class ExactColorComputer {

    public static final int SIZE = 128;

    private ExactColorComputer() {
    }

    /**
     * Computes the exact colors for the given map and caches the result in
     * {@link MapExactColorCache#SERVER}. Returns {@code null} when the map's region chunk is not
     * loaded on the server (so the caller can skip far maps instead of sending a wrong/empty packet).
     */
    public static int[] computeAndCache(Level level, MapItemSavedData data) {
        if (level == null || level.isClientSide()) {
            return null;
        }
        int stride = 1 << (data.scale & 0xFF);
        int halfBlocks = 64 * stride;
        int minCx = (data.centerX - halfBlocks) >> 4;
        int maxCx = (data.centerX + halfBlocks) >> 4;
        int minCz = (data.centerZ - halfBlocks) >> 4;
        int maxCz = (data.centerZ + halfBlocks) >> 4;
        // Load the map's own region on the server before scanning. Otherwise, for a map whose region is
        // not currently loaded (e.g. an old map in an item frame far away, or a map you're simply not
        // standing in), the scan would find no RGB blocks and the client would keep showing vanilla
        // approximate dots. The client overlay only needs the resulting color array (delivered via packet),
        // so once we compute here the client can paint exact colors without its own chunks being loaded.
        //
        // Only the core window (the chunks the 128x128 scan actually samples) is force-loaded. It used to
        // load one chunk of padding on every side as well, which for a small-scale map was more than half
        // the work: scale 0 needs 64 core chunks but was loading 121. The padding chunks are the ones a
        // player standing at the art does not have loaded either, so requiring them also made this bail out
        // with null far more often than necessary — and every null result means the whole sweep is retried
        // on a later pass.
        int loaded = 0;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    level.getChunk(cx, cz);
                    loaded++;
                }
            }
        }
        // Refuse to scan a region that is still not loaded. A blind scan finds no RGB block at all, and an
        // all-zero result is sent to the client as "this map has no RGB blocks" — which ERASES the colors
        // that client already had, so the map falls back to plain white. Returning null keeps the client's
        // colors intact and lets a later tick retry once the region really is there.
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return null;
                }
            }
        }

        int[] exact = compute(level, data);
        if (exact == null) {
            return null; // the region was only half ready (see compute): do not cache, do not send
        }
        if (loaded > 0) {
            // Chunk loads are the expensive part of a scan (disk I/O, block entities, lighting), so this
            // line is the one to watch when looking for server load caused by this mod: a burst of these
            // means regions are being force-loaded rather than simply read.
            MapExactColorCache.DBG.info("[MapExact] SERVER scanned map centred on ({}, {}) dim={} scale={} — force-loaded {} chunk(s)",
                    data.centerX, data.centerZ, data.dimension.identifier(), data.scale, loaded);
        }
        byte[] colors = data.colors;
        MapExactColorCache.putServer(data, exact, colors != null ? java.util.Arrays.hashCode(colors) : 0);
        return exact;
    }

    /**
     * Maps a world position to that map's pixel index, or {@code -1} when the position is not on this map.
     *
     * <p>Kept here so the pixel mapping (vanilla's {@code >> scale} / {@code << scale} layout) exists in
     * exactly one place — a hand-written copy elsewhere used {@code / stride} and drifted one pixel for maps
     * centred on odd negative coordinates.</p>
     */
    public static int pixelIndex(MapItemSavedData data, int x, int z) {
        int scale = data.scale & 0xFF;
        int i = (x >> scale) - (data.centerX >> scale) + 64;
        int j = (z >> scale) - (data.centerZ >> scale) + 64;
        if (i < 0 || i >= SIZE || j < 0 || j >= SIZE) {
            return -1;
        }
        return i + j * SIZE;
    }

    /**
     * Scans the region of {@code data} in {@code level} and returns the exact color of every pixel.
     *
     * @return the color array, or {@code null} when the scan cannot be trusted (an RGB block was found
     *         whose block entity was missing, i.e. the chunk was not fully loaded yet). Callers must treat
     *         {@code null} as "unknown", never as "no RGB blocks": a wrong empty result wipes the colors
     *         the client already has and the map turns white.
     */
    public static int[] compute(Level level, MapItemSavedData data) {
        // Vanilla maps use bit shifts: the pixel-to-world mapping is
        //   worldX = ((centerX >> scale) + i - 64) << scale
        // Using `/ stride` and `* stride` instead only agrees for non-negative coordinates — for a map
        // centred on an odd negative coordinate it lands one pixel off, which would shift our overlay
        // relative to the terrain vanilla drew.
        int scale = data.scale & 0xFF;
        int baseX = data.centerX >> scale;
        int baseZ = data.centerZ >> scale;
        int minY = level.getMinY();
        int maxY = minY + level.getHeight() - 1;
        int[] exact = new int[SIZE * SIZE];
        boolean blockEntityMissing = false;
        for (int j = 0; j < SIZE; j++) {
            for (int i = 0; i < SIZE; i++) {
                int wx = (baseX + i - 64) << scale;
                int wz = (baseZ + j - 64) << scale;
                int surfaceY = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz);
                int topY = Math.min(maxY, surfaceY + 2);
                int color = 0;
                // Walk down to the first block the map actually draws and let that block decide the pixel.
                // Vanilla's rule is "the topmost block with a map color", so blocks the map ignores (air,
                // glass, ...) are skipped instead of ending the search: the previous fixed "surface - 4"
                // window simply gave up and left those pixels uncolored whenever the art sat deeper under
                // an overhang, which showed up as white patches on the map.
                for (int yy = topY; yy >= minY; yy--) {
                    BlockPos p = new BlockPos(wx, yy, wz);
                    BlockState state = level.getBlockState(p);
                    if (state.getMapColor(level, p) == MapColor.NONE) {
                        continue; // not drawn on the map at all
                    }
                    if (state.getBlock() instanceof RGBBlock) {
                        BlockEntity blockEntity = level.getBlockEntity(p);
                        if (blockEntity instanceof RGBBlockEntity rgb) {
                            if (rgb.getColor() != -1) {
                                color = 0xFF000000 | (rgb.getColor() & 0xFFFFFF);
                            }
                        } else {
                            // An RGB block always has a block entity, so a missing one means the chunk is
                            // loaded but its block entities are not there yet. Scanning on would silently
                            // drop this pixel — and a partially blind scan is exactly what produced the
                            // "one pixel off / all white" flapping between passes.
                            blockEntityMissing = true;
                        }
                    }
                    break; // the first drawn block decides this pixel
                }
                exact[i + j * SIZE] = color;
            }
        }
        return blockEntityMissing ? null : exact;
    }
}
