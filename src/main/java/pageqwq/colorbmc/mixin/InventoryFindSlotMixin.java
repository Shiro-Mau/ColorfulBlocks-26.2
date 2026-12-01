package pageqwq.colorbmc.mixin;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pageqwq.colorbmc.item.RGBBlockItem;

/**
 * Makes vanilla's inventory search find ColorBlocks concrete whatever colour it carries.
 *
 * <p>Litematica's easy place looks up the required item in the player's inventory before switching it into
 * the hand. The blueprint colour lives in an item component, so the stock search (which compares components
 * as well) only ever matched concrete of exactly the same colour — with any other colour in the pack, easy
 * place silently refused to place anything. Matching RGB concrete by item type makes a single colour in the
 * inventory sufficient; the exact per-position colour is applied separately.</p>
 */
@Mixin(Inventory.class)
public class InventoryFindSlotMixin {

    @Inject(
            method = "findSlotMatchingItem(Lnet/minecraft/world/item/ItemStack;)I",
            at = @At("HEAD"),
            cancellable = true
    )
    private void rgbblocks$findRgbByItem(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        try {
            if (stack.isEmpty() || !(stack.getItem() instanceof RGBBlockItem)) {
                return;
            }
            Inventory self = (Inventory) (Object) this;
            for (int slot = 0; slot < self.getContainerSize(); slot++) {
                ItemStack candidate = self.getItem(slot);
                if (!candidate.isEmpty() && candidate.getItem() == stack.getItem()) {
                    cir.setReturnValue(slot);
                    return;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to vanilla behaviour.
        }
    }
}