package pageqwq.colorbmc.mixin.litematica;

import fi.dy.masa.litematica.world.WorldSchematic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;
import pageqwq.colorbmc.client.EasyPlaceColorSync;
import pageqwq.colorbmc.item.RGBBlockItem;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

/**
 * Gives Litematica's easy place the per-position concrete colour.
 *
 * <p>Easy place asks {@code MaterialCache.getRequiredBuildItemForState(state, world, pos)} for the item it
 * should place. Every RGB concrete block shares one block state, so the cached item carries no colour; the
 * {@code world} argument is the schematic world, whose block entity at {@code pos} knows the real colour.
 * A copy of the stack with COLOR/DYED_COLOR written on it is handed back — that is what makes creative-mode
 * easy place place perfectly coloured blocks.</p>
 *
 * <p>Survival needs more than that (the client may not decide the contents of the player's inventory), so
 * the colour is additionally reported to the server through {@link EasyPlaceColorSync}.</p>
 *
 * <p>{@code remap = false} is required because Litematica ships with named (Mojang) mappings and this method
 * has to be matched literally.</p>
 */
@Mixin(targets = "fi.dy.masa.litematica.materials.MaterialCache")
public class LitematicaBuildItemColorMixin {

    private static final Logger LOGGER = LogManager.getLogger("ColorBlockEASYPLACE");

    @Inject(
            method = "getRequiredBuildItemForState(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"),
            cancellable = true,
            remap = false
    )
    private static void onGetRequiredBuildItem(BlockState state, Level world, BlockPos pos, CallbackInfoReturnable<ItemStack> cir) {
        try {
            ItemStack stack = cir.getReturnValue();
            if (stack == null || stack.isEmpty()) return;
            if (!(stack.getItem() instanceof RGBBlockItem)) return;

            // The world argument is the WorldSchematic (or the fallback global schematic world).
            BlockEntity be = null;
            if (world instanceof WorldSchematic ws) {
                be = ws.getBlockEntity(pos);
            }
            if (be == null) {
                WorldSchematic ws = fi.dy.masa.litematica.world.SchematicWorldHandler.getSchematicWorld();
                if (ws != null) be = ws.getBlockEntity(pos);
            }
            if (!(be instanceof RGBBlockEntity rgb) || rgb.getColor() == -1) return;

            int color = rgb.getColor();
            // Hand back a copy so the shared cached instance keeps its default state for other positions.
            ItemStack colored = stack.copy();
            colored.set(DataComponentRegistry.COLOR, color);
            colored.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
            cir.setReturnValue(colored);

            EasyPlaceColorSync.send(pos, color);
        } catch (Throwable t) {
            LOGGER.error("[EASYPLACE] mixin error", t);
        }
    }
}