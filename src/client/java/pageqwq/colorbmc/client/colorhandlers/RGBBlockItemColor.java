package pageqwq.colorbmc.client.colorhandlers;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import pageqwq.colorbmc.item.RGBBlockItem;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

public class RGBBlockItemColor implements ItemTintSource {
    @Override
    public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
        if (stack.getItem() instanceof RGBBlockItem) {
            return stack.getOrDefault(DataComponentRegistry.COLOR, -1);
        }
        return -1;
    }

    @Override
    public MapCodec<? extends ItemTintSource> type() {
        // Return a dummy codec - this is used for data-driven tint sources
        // For mod-registered tint sources, this won't be called
        throw new UnsupportedOperationException("Not a data-driven tint source");
    }
}
