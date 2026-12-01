package pageqwq.colorbmc.client.colorhandlers;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import pageqwq.colorbmc.item.PaintBucketItem;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

public class PaintBucketItemColor implements ItemTintSource {
    @Override
    public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
        if (stack.getItem() instanceof PaintBucketItem) {
            return stack.getOrDefault(DataComponentRegistry.COLOR, -1);
        }
        return -1;
    }

    @Override
    public MapCodec<? extends ItemTintSource> type() {
        throw new UnsupportedOperationException("Not a data-driven tint source");
    }
}
