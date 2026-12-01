package pageqwq.colorbmc.mixin;

import net.minecraft.client.resources.MapTextureManager;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import pageqwq.colorbmc.client.MapOverlayPainter;

/**
 * Two small jobs on the texture manager, both about {@code MapTextureManager.MapInstance} (a private inner
 * class, so it cannot be named from source):
 *
 * <ol>
 *   <li>Remember which map id each instance belongs to. The instance only holds {@code MapItemSavedData},
 *       and the overlay needs the id to find the server-sent exact colors. This method is handed both
 *       values and runs for every map whose texture is created or re-created.</li>
 *   <li>Repaint a map whose colors arrived while it was already on screen. Our network packets take no part
 *       in vanilla's dirty tracking, so without this a newly pushed color would only appear after the world
 *       was reloaded. The painting itself happens in {@link MapInstanceMixin}, at the upload inside
 *       {@code updateTextureIfNeeded}; re-preparing the texture here is what triggers it.</li>
 * </ol>
 *
 * <p>Like {@link MapInstanceMixin}, this class declares no static members of its own: Mixin rejects a mixin
 * containing any non-private static method, and does so with nothing but a log line.</p>
 */
@Mixin(MapTextureManager.class)
public class MapTextureManagerMixin {

    @Inject(method = "getOrCreateMapInstance", at = @At("HEAD"))
    private void rgbblocks$rememberMapId(MapId mapId, MapItemSavedData data, CallbackInfoReturnable<?> cir) {
        try {
            MapOverlayPainter.rememberMapId(data, mapId.id());
        } catch (Throwable ignored) {
            // Never disturb rendering.
        }
    }

    @Inject(
            method = "update(Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;)V",
            at = @At("RETURN")
    )
    private void rgbblocks$repaintWhenColorsArrive(MapId mapId, MapItemSavedData data, CallbackInfo ci) {
        try {
            if (pageqwq.colorbmc.map.MapExactColorCache.CLIENT_EXACT.get(mapId.id()) == null) {
                return; // nothing pushed yet for this map
            }
            ((MapTextureManager) (Object) this).prepareMapTexture(mapId, data);
        } catch (Throwable ignored) {
            // Rendering must never be disturbed by this.
        }
    }
}
