package pageqwq.colorbmc.mixin.litematica;

import fi.dy.masa.litematica.render.schematic.BlockTintCache;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import pageqwq.colorbmc.block.RGBBlock;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;

/**
 * Soft-dependency integration with Litematica (only active when Litematica is installed; the mixin
 * config is {@code required: false}).
 *
 * Litematica renders schematic previews (the ghost/blueprint blocks) through its own
 * {@link BlockTintCache}, which reads block tints from the global {@code BlockColors}. Our
 * {@code RGBBlockColor} tint source is registered there, but during a schematic preview the color
 * sometimes is not surfaced (the block entity in Litematica's schematic world may not carry the
 * stored {@code color}). This mixin re-applies the color directly from the block entity that the
 * preview world does expose, so the preview shows the real shade. It is fully defensive: when there
 * is no usable color it simply falls through to Litematica's normal behavior.
 */
@Mixin(BlockTintCache.class)
public class LitematicaBlockTintMixin {

    @Inject(method = "calculate", at = @At("HEAD"), cancellable = true)
    private void rgbblocks$tint(BlockAndTintGetter world, BlockState state, BlockPos pos, int tintIndex, CallbackInfoReturnable<Integer> cir) {
        if (!(state.getBlock() instanceof RGBBlock)) {
            return;
        }
        try {
            int color = rgbblocks$colorAt(world, pos);
            if (color == -1) {
                color = rgbblocks$colorAt(world, pos.below());
            }
            if (color != -1) {
                cir.setReturnValue(color);
                cir.cancel();
            }
        } catch (Throwable ignored) {
            // Never break Litematica's own tint/rendering if something unexpected happens.
        }
    }

    private static int rgbblocks$colorAt(BlockAndTintGetter world, BlockPos pos) {
        if (pos == null || world == null) {
            return -1;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity instanceof RGBBlockEntity rgb && rgb.getColor() != -1) {
            return rgb.getColor();
        }
        return -1;
    }
}
