package pageqwq.colorbmc.mixin.litematica;

import fi.dy.masa.malilib.util.InventoryUtils;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pageqwq.colorbmc.item.RGBBlockItem;

/**
 * Makes Litematica treat every ColorBlocks concrete as the same item, whatever colour it carries.
 *
 * <p>Litematica's easy place first looks for a slot holding the required item ({@code
 * InventoryUtils.getMainHandSlotForItem} → malilib's stack comparison). Because the blueprint colour
 * is stored as an item component, that comparison only succeeded when the player happened to carry
 * concrete of the exact same colour — otherwise easy place refused to place anything, i.e. "you must
 * hold this colour to build here".</p>
 *
 * <p>The two {@code ignoreNbt} / {@code ignoreDurability} helpers are the ones Litematica uses for
 * that lookup, so short-circuiting them for RGB blocks makes any concrete colour usable. Easy place
 * still writes the blueprint colour onto the stack it places, so the placed block keeps its exact
 * per-position colour.</p>
 */
@Mixin(value = InventoryUtils.class, remap = false)
public class MalilibItemCompareMixin {

    @Inject(
            method = "areStacksEqualIgnoreNbt(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void rgbblocks$sameBlockIgnoreColor(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (rgbblocks$isSameRgbBlock(first, second)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(
            method = "areStacksEqual(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void rgbblocks$sameBlockStrict(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (rgbblocks$isSameRgbBlock(first, second)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(
            method = "areStacksEqualIgnoreDurability(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void rgbblocks$sameBlockIgnoreColorAndDurability(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
        if (rgbblocks$isSameRgbBlock(first, second)) {
            cir.setReturnValue(true);
        }
    }

    private static boolean rgbblocks$isSameRgbBlock(ItemStack first, ItemStack second) {
        if (first.isEmpty() || second.isEmpty()) {
            return false;
        }
        if (!(first.getItem() instanceof RGBBlockItem)) {
            return false;
        }
        return first.getItem() == second.getItem();
    }
}