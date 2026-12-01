package pageqwq.colorbmc.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.component.DyedItemColor;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;
import pageqwq.colorbmc.util.registries.BlockEntityRegistry;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

public class RGBBlock extends Block implements EntityBlock {
    public RGBBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return BlockEntityRegistry.RGB.create(pos, state);
    }

    /**
     * Make pick-block (and schematic mods such as Litematica) receive an item that already carries the
     * block's exact color in its data components. Without this, every RGB block yields the same
     * undyed {@code RGBBlockItem}, so a schematic's material list collapses all colors into one entry and
     * "easy place" drops the color (placing the default block). With the component present, the placed
     * item re-applies the color through {@code RGBBlockEntity.applyImplicitComponents}.
     */
    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        ItemStack stack = super.getCloneItemStack(level, pos, state, includeData);
        if (level.getBlockEntity(pos) instanceof RGBBlockEntity blockEntity && blockEntity.getColor() != -1) {
            // DYED_COLOR is what Litematica reads to place the correct colored block during easy place
            // (and pick-block); COLOR is our own component used by applyImplicitComponents. Both are needed:
            // without DYED_COLOR, easy place drops to the undyed item.
            stack.set(DataComponentRegistry.COLOR, blockEntity.getColor());
            stack.set(DataComponents.DYED_COLOR, new DyedItemColor(blockEntity.getColor()));
        }
        return stack;
    }
}
