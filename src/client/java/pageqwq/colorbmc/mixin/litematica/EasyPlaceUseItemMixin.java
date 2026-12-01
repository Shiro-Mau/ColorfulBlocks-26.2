package pageqwq.colorbmc.mixin.litematica;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pageqwq.colorbmc.client.EasyPlaceColorSync;

/**
 * Reports the schematic colour of the position about to be built on.
 *
 * <p>Litematica's easy place ends up calling {@code MultiPlayerGameMode.useItemOn} to perform the actual
 * block placement (its {@code WorldUtils} references exactly this method), so hooking it gives the one
 * thing the colour sync needs: the position being built on. Both the clicked position and the position
 * in front of the clicked face are reported, because a block lands in whichever of the two is free.</p>
 *
 * <p>This runs before the use-item packet is sent, so the request reaches the server slightly earlier
 * than the block itself — which is why the server keeps each request alive for a few ticks.</p>
 */
@Mixin(MultiPlayerGameMode.class)
public class EasyPlaceUseItemMixin {

    @Inject(
            method = "useItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
            at = @At("HEAD")
    )
    private void rgbblocks$requestSchematicColor(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                                 CallbackInfoReturnable<InteractionResult> cir) {
        try {
            if (hit == null) {
                return;
            }
            BlockPos hitPos = hit.getBlockPos();
            EasyPlaceColorSync.request(hitPos);
            EasyPlaceColorSync.request(hitPos.relative(hit.getDirection()));
        } catch (Throwable ignored) {
            // Never interfere with the interaction itself.
        }
    }

    /**
     * Runs after the client has predicted the placement, and gives the freshly predicted block its
     * schematic colour immediately instead of waiting for the server's block entity data.
     */
    @Inject(
            method = "useItemOn(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;",
            at = @At("RETURN")
    )
    private void rgbblocks$colorPredictedBlock(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                               CallbackInfoReturnable<InteractionResult> cir) {
        try {
            if (hit == null) {
                return;
            }
            BlockPos hitPos = hit.getBlockPos();
            EasyPlaceColorSync.applyLocally(hitPos);
            EasyPlaceColorSync.applyLocally(hitPos.relative(hit.getDirection()));
        } catch (Throwable ignored) {
            // Never interfere with the interaction itself.
        }
    }
}