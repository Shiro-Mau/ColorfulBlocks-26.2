package pageqwq.colorbmc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import pageqwq.colorbmc.client.gui.screen.ColorSelectScreen;
import pageqwq.colorbmc.util.ClientPlayHelper;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

public class ClientPlayHelperImpl implements ClientPlayHelper {

    /** Screen queued by {@link #openColorSelectScreen}, opened from the client tick (see below). */
    private static ColorSelectScreen pendingScreen;

    @Override
    public void openColorSelectScreen(Player player, int color, boolean isRGBSelected) {
        // Deliberately NOT opened here. This is reached from PaintBucketItem.use()/useOn(), i.e. from inside the
        // client tick's item-use path, and opening a screen there forced an immediate render
        // (Minecraft.setScreenAndShow) within the frame that was already running. MC 26.2 permits the
        // background blur only once per frame, so that second request threw
        // "IllegalStateException: Can only blur once per frame" and crashed the client.
        // Queueing it and opening it from the client tick puts it on the same safe path vanilla uses for its
        // own screens.
        pendingScreen = new ColorSelectScreen(color, isRGBSelected);
    }

    /** Opens a queued colour screen. Called once per client tick from the client initialiser. */
    public static void openPendingScreen() {
        ColorSelectScreen screen = pendingScreen;
        if (screen == null) {
            return;
        }
        pendingScreen = null;
        // Opened from the tick, not from inside the item-use path — that is what made the difference.
        Minecraft.getInstance().setScreenAndShow(screen);
    }
}