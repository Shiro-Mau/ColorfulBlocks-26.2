package pageqwq.colorbmc.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import pageqwq.colorbmc.map.MapExactColorCache;

import java.util.HashMap;
import java.util.Map;

/**
 * Paints the exact RGB colors of our blocks into a map's texture image.
 *
 * <p>Vanilla draws the whole map normally (terrain, oceans, markers all correct) and we only overwrite the
 * pixels that belong to our RGB blocks. Exact colors come from the server; a map the server has not spoken
 * about is left entirely to vanilla, so a missed update stays obvious (the blocks show their plain block
 * map color) instead of hiding behind a plausible-looking approximation.</p>
 *
 * <h2>Why this is not inside the mixin</h2>
 *
 * <p>Mixin rejects a mixin class that declares <em>any</em> non-private static method, and it rejects the
 * whole mixin when it does — silently, at runtime, with only a log line. Keeping the state and the painting
 * logic in this plain class leaves the mixins with nothing but injection points, which is the only shape
 * that reliably applies.</p>
 *
 * <h2>Why the pixels are written when they are</h2>
 *
 * <p>{@code MapTextureManager.MapInstance.updateTextureIfNeeded()} paints the image from
 * {@code data.colors}, writing every pixel through {@link MapColor#getColorFromPackedId} and then calling
 * {@link DynamicTexture#upload()}. The mixin calls us immediately before that single upload, so vanilla's
 * own upload carries our pixels to the GPU and the image other consumers read already contains them.</p>
 *
 * <p>That position is what keeps the mod working alongside ImmediatelyFast's {@code map_atlas_generation}
 * feature. That feature stops rendering the map's own texture: {@code MapRenderer} is redirected to a shared
 * atlas, and ImmediatelyFast copies the map image into that atlas at the {@code RETURN} of
 * {@code updateTextureIfNeeded}. Writing before the upload therefore lands our pixels in the atlas too. An
 * earlier version wrote them at the {@code RETURN} of {@code prepareMapTexture} instead — after
 * ImmediatelyFast had already copied the untouched image — so the atlas, which is what is actually on
 * screen, kept the vanilla colors and the map painting looked white.</p>
 *
 * <p>Two details decide whether the result actually <em>looks</em> right:</p>
 * <ul>
 *   <li><b>Shading.</b> Vanilla does not store plain colors in {@code data.colors}: each byte packs
 *       {@code mapColorId * 4 + brightnessId}, and the renderer multiplies the color by that brightness
 *       ({@link MapColor.Brightness#modifier}). Writing the raw color made overlaid blocks brighter than
 *       everything around them. We apply one uniform brightness rather than copying the shade vanilla
 *       assigned to each pixel, because that shade includes a border effect on the northernmost row which
 *       painted a bright stripe along the top edge of the art.</li>
 *   <li><b>Locked maps.</b> A locked map must never change, so it is never guessed at locally. The server
 *       freezes locked maps and still sends their colors, so a client with an empty cache does not show
 *       them as plain white.</li>
 * </ul>
 */
public final class MapOverlayPainter {

    private static final Logger LOGGER = LoggerFactory.getLogger("MapOverride");
    private static final int SIZE = 128;

    /**
     * A {@code MapInstance} holds its map only as a {@link MapItemSavedData}; the id needed to find the
     * server-sent colors is not stored on it. {@code MapTextureManager.getOrCreateMapInstance} receives both
     * values and runs for every map whose texture is created or re-created, so the pairing is recorded
     * there — keyed by the very data instance the map instance ends up holding, which keeps the lookup exact
     * even after a world reload replaces the data object.
     */
    private static final Map<MapItemSavedData, Integer> ID_BY_DATA = new HashMap<>();

    /** Rebuilt overlay arrays, so the per-pixel shading maths only runs when the map actually changes. */
    private static final Map<Integer, CachedOverlay> OVERLAY_CACHE = new HashMap<>();

    /** Upper bound on how many distinct colors are counted for the diagnostic line below. */
    private static final int DISTINCT_CAP = 4096;

    private record CachedOverlay(int[] exact, int colorsHash, int[] shaded, int pixels, int distinct, int sample) {
    }

    /**
     * One diagnostic line per map, emitted only when its state changes: this settles from the log (rather
     * than by guesswork) whether a map was actually overlaid by us — and from which source — or was left
     * entirely to vanilla.
     *
     * <p>{@code applied} says whether the pixels really reached the map image, and {@code distinct} /
     * {@code sample} describe what the pushed colors contain — an all-white map is {@code distinct=1
     * sample=#FFFFFF} while a real picture has many colors. Together they separate the three possible
     * culprits: nothing pushed, white colors pushed, or colors pushed but not drawn.</p>
     */
    private static final Map<Integer, String> LAST_STATE = new HashMap<>();

    private MapOverlayPainter() {
    }

    /** Records which map id a texture instance belongs to. Called for every created/re-created instance. */
    public static void rememberMapId(MapItemSavedData data, int id) {
        if (data != null && ID_BY_DATA.size() < 1024) {
            ID_BY_DATA.put(data, id);
        }
    }

    /**
     * Writes this map's overlay into {@code texture} just before vanilla uploads it.
     *
     * @param data    the map data the texture instance is rendering (may be {@code null})
     * @param texture the instance's texture (may be {@code null})
     */
    public static void paintBeforeUpload(MapItemSavedData data, DynamicTexture texture) {
        try {
            if (data == null || texture == null) {
                return;
            }
            Integer id = ID_BY_DATA.get(data);
            if (id == null) {
                return; // texture created before its id was seen; the next repaint picks it up
            }
            paint(id, data, texture);
        } catch (Throwable ignored) {
            // Rendering must never be disturbed by this.
        }
    }

    private static void paint(int id, MapItemSavedData data, DynamicTexture texture) {
        int[] exact = MapExactColorCache.CLIENT_EXACT.get(id);
        if (exact == null) {
            // The server has not spoken about this map: leave vanilla entirely alone rather than guess.
            logState(id, "none", 0, data.locked, false);
            return;
        }

        byte[] colors = data.colors;
        int[] overlay = colors == null ? null : overlayFor(id, colors, exact);
        int pixels = overlay == null ? 0 : pixelsOf(id, overlay);
        if (pixels == 0) {
            logState(id, "server", 0, data.locked, false);
            return; // no RGB blocks on this map -> nothing to overlay
        }

        NativeImage image = texture.getPixels();
        if (image == null) {
            logState(id, "server", pixels, data.locked, false);
            return;
        }
        for (int j = 0; j < SIZE; j++) {
            for (int i = 0; i < SIZE; i++) {
                int index = i + j * SIZE;
                if (overlay[index] != 0) {
                    image.setPixel(i, j, overlay[index]);
                }
            }
        }
        // applied=true means the colors are in the image that this very call is about to upload.
        logState(id, "server", pixels, data.locked, true);
    }

    private static void logState(int id, String source, int pixels, boolean locked, boolean applied) {
        CachedOverlay cached = OVERLAY_CACHE.get(id);
        String state = "source=" + source + " pixels=" + pixels + " locked=" + locked + " applied=" + applied
                + (cached == null ? ""
                        : " distinct=" + (cached.distinct() < 0 ? DISTINCT_CAP + "+" : String.valueOf(cached.distinct()))
                                + " sample=" + hex(cached.sample()));
        if (state.equals(LAST_STATE.get(id))) {
            return;
        }
        LAST_STATE.put(id, state);
        LOGGER.info("[MapExact] client map {}: {}", id, state);
    }

    private static String hex(int argb) {
        return String.format("#%06X", argb & 0xFFFFFF);
    }

    private static int pixelsOf(int id, int[] overlay) {
        CachedOverlay cached = OVERLAY_CACHE.get(id);
        return cached != null && cached.shaded() == overlay ? cached.pixels() : 0;
    }

    /**
     * Builds (or reuses) the overlay array: the exact ARGB color of every RGB-block pixel, scaled by one
     * uniform brightness.
     */
    private static int[] overlayFor(int id, byte[] colors, int[] exact) {
        int colorsHash = java.util.Arrays.hashCode(colors);
        CachedOverlay cached = OVERLAY_CACHE.get(id);
        if (cached != null && cached.exact() == exact && cached.colorsHash() == colorsHash) {
            return cached.shaded();
        }

        int[] shaded = new int[SIZE * SIZE];
        int pixels = 0;
        int sample = 0;
        boolean distinctCapped = false;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        // One uniform brightness instead of copying whatever shade vanilla assigned to each pixel: vanilla
        // shades by terrain relief, including a border effect on the northernmost row, which used to paint
        // a bright stripe along the top edge of the art.
        int modifier = MapColor.Brightness.NORMAL.modifier;
        for (int index = 0; index < shaded.length; index++) {
            int argb = exact[index];
            if (argb == 0) {
                continue; // not an RGB block (== "leave vanilla pixel alone")
            }
            shaded[index] = shade(argb, modifier);
            pixels++;
            if (sample == 0) {
                sample = argb;
            }
            if (!distinctCapped) {
                seen.add(argb & 0xFFFFFF);
                if (seen.size() > DISTINCT_CAP) {
                    distinctCapped = true;
                }
            }
        }

        if (OVERLAY_CACHE.size() > 256) {
            OVERLAY_CACHE.clear();
        }
        OVERLAY_CACHE.put(id, new CachedOverlay(exact, colorsHash, shaded, pixels,
                distinctCapped ? -1 : seen.size(), sample));
        return shaded;
    }

    private static int shade(int argb, int modifier) {
        if (modifier >= 255) {
            return argb;
        }
        int r = ((argb >> 16) & 0xFF) * modifier / 255;
        int g = ((argb >> 8) & 0xFF) * modifier / 255;
        int b = (argb & 0xFF) * modifier / 255;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
