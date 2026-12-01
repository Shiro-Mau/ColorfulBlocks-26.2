package pageqwq.colorbmc.server;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import pageqwq.colorbmc.map.MapExactColorCache;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Persists the frozen colors of locked maps next to the world they belong to.
 *
 * <p>A locked map must stay exactly as it was locked, so its exact colors may not be recomputed from the
 * world. Keeping them only in memory meant a game restart recomputed them and the locked picture silently
 * changed. This store writes them into the world's own folder, i.e. <b>one file per save</b> — that is
 * required, not a choice: map ids are only unique inside a world (and per dimension inside it), so a single
 * global file would mix up unrelated maps from different saves.</p>
 *
 * <p>The file is small (only locked maps that actually contain RGB blocks: 128x128 ints each) and is plain
 * data — copying a world copies it too, and deleting it is harmless (locked maps then simply get recomputed
 * once, exactly like before this store existed).</p>
 */
public final class LockedMapColorStore {

    private static final String FILE_NAME = "colorblockmc_locked_maps.bin";
    private static final int MAGIC = 0x43424C4D; // "CBLM"
    private static final int VERSION = 1;
    private static final int EXPECTED_LENGTH = 128 * 128;

    private static Path file;

    private LockedMapColorStore() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(LockedMapColorStore::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
    }

    private static void load(MinecraftServer server) {
        MapExactColorCache.LOCKED_SNAPSHOT.clear();
        try {
            file = server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
        } catch (Throwable t) {
            file = null;
            MapExactColorCache.DBG.error("[MapExact] could not resolve the world folder for locked map colors", t);
            return;
        }

        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                return;
            }
            int count = in.readInt();
            for (int i = 0; i < count; i++) {
                String key = in.readUTF();
                int length = in.readInt();
                if (length != EXPECTED_LENGTH) {
                    return; // malformed: stop rather than keep reading garbage
                }
                int[] colors = new int[length];
                for (int k = 0; k < length; k++) {
                    colors[k] = in.readInt();
                }
                // An all-empty snapshot carries no picture at all, so replaying it can only ever make a
                // locked map show plain white. Older builds could store one when the scan ran in the wrong
                // dimension; drop it so the map is recomputed (correctly) once instead of staying blank.
                boolean any = false;
                for (int value : colors) {
                    if (value != 0) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    MapExactColorCache.DBG.info("[MapExact] dropped an empty locked snapshot for {} (it will be recomputed)", key);
                    continue;
                }
                MapExactColorCache.LOCKED_SNAPSHOT.put(key, colors);
            }
            MapExactColorCache.DBG.info("[MapExact] loaded {} locked map color set(s)", count);
        } catch (NoSuchFileException ignored) {
            // No locked map has been saved in this world yet.
        } catch (Throwable t) {
            MapExactColorCache.DBG.error("[MapExact] failed to read locked map colors", t);
        }
    }

    /** Writes the current snapshots out. Called when one is added and when the server stops. */
    public static void save() {
        if (file == null) {
            return;
        }
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(MapExactColorCache.LOCKED_SNAPSHOT.size());
            for (Map.Entry<String, int[]> entry : MapExactColorCache.LOCKED_SNAPSHOT.entrySet()) {
                out.writeUTF(entry.getKey());
                out.writeInt(entry.getValue().length);
                for (int value : entry.getValue()) {
                    out.writeInt(value);
                }
            }
        } catch (Throwable t) {
            MapExactColorCache.DBG.error("[MapExact] failed to write locked map colors", t);
        }
    }
}