package pageqwq.colorbmc.mixin;

import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import pageqwq.colorbmc.client.MapOverlayPainter;

/**
 * Hook that lets the mod paint its exact block colors into a map texture.
 *
 * <p>This class deliberately contains nothing but shadow fields and one private instance method. Mixin
 * refuses to apply a mixin that declares <em>any</em> non-private static method, and when it refuses it
 * does so silently apart from a log line — two earlier builds of this fix were disabled exactly that way
 * (first a wrong target class, then a {@code public static} helper). All state and logic live in
 * {@link MapOverlayPainter}.</p>
 *
 * <p>The target is the inner class, not {@code MapTextureManager}: {@code updateTextureIfNeeded} and the
 * {@code data}/{@code texture} fields do not exist on the outer class.</p>
 */
@Mixin(targets = "net.minecraft.client.resources.MapTextureManager$MapInstance")
public abstract class MapInstanceMixin {

    /** The map this instance renders. */
    @Shadow
    private MapItemSavedData data;

    /** The image a map is drawn from; vanilla uploads it at the end of {@code updateTextureIfNeeded}. */
    @Shadow
    private DynamicTexture texture;

    /**
     * Runs immediately before vanilla uploads the freshly painted map image, so the overlay is part of that
     * very upload — and therefore also part of the image ImmediatelyFast copies into its atlas afterwards.
     */
    @Inject(
            method = "updateTextureIfNeeded",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void rgbblocks$overlay(CallbackInfo ci) {
        MapOverlayPainter.paintBeforeUpload(this.data, this.texture);
    }
}
