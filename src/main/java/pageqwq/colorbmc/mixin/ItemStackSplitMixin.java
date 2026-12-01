package pageqwq.colorbmc.mixin;

import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pageqwq.colorbmc.item.PaintBucketItem;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

/**
 * Keeps paint-bucket wear attached to a single bucket when a stack is split apart.
 *
 * <p>Every item in an MC stack shares the same components, so the remaining uses of a paint bucket
 * live on the whole stack. Using the stack therefore "wears" the stack value, and splitting it in
 * the inventory used to copy that worn value onto the newly created stack as well — so after one
 * use, every bucket you split off looked used too.</p>
 *
 * <p>Instead, the stack that stays behind keeps the wear (that is the bucket you were actually
 * using) and the stack handed out by {@code split} is a fresh, full bucket.</p>
 */
@Mixin(ItemStack.class)
public class ItemStackSplitMixin {

    @Inject(method = "split(I)Lnet/minecraft/world/item/ItemStack;", at = @At("RETURN"))
    private void rgbblocks$refillSplitBucket(int amount, CallbackInfoReturnable<ItemStack> cir) {
        try {
            ItemStack split = cir.getReturnValue();
            if (split.isEmpty() || !(split.getItem() instanceof PaintBucketItem)) {
                return;
            }

            ItemStack self = (ItemStack) (Object) this;
            int remaining = self.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, PaintBucketItem.MAX_USES);
            if (remaining < PaintBucketItem.MAX_USES) {
                split.set(DataComponentRegistry.PAINT_DURABILITY, PaintBucketItem.MAX_USES);
            }
        } catch (Throwable ignored) {
            // Never interfere with vanilla stack splitting.
        }
    }
}