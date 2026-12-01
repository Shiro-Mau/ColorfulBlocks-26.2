package pageqwq.colorbmc.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import pageqwq.colorbmc.block.entity.RGBBlockEntity;
import pageqwq.colorbmc.util.ClientProxy;
import pageqwq.colorbmc.util.registries.BlockRegistry;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

import java.util.Set;
import java.util.function.Consumer;

public class PaintBucketItem extends Item {
    private static final Set<Block> VANILLA_CONCRETE = Set.of(
        Blocks.CONCRETE.white(), Blocks.CONCRETE.orange(), Blocks.CONCRETE.magenta(),
        Blocks.CONCRETE.lightBlue(), Blocks.CONCRETE.yellow(), Blocks.CONCRETE.lime(),
        Blocks.CONCRETE.pink(), Blocks.CONCRETE.gray(), Blocks.CONCRETE.lightGray(),
        Blocks.CONCRETE.cyan(), Blocks.CONCRETE.purple(), Blocks.CONCRETE.blue(),
        Blocks.CONCRETE.brown(), Blocks.CONCRETE.green(), Blocks.CONCRETE.red(),
        Blocks.CONCRETE.black()
    );

    public static final int MAX_USES = DataComponentRegistry.PAINT_MAX_USES;

    public PaintBucketItem(Properties properties) {
        super(properties);
    }

    /**
     * Apply one unit of wear to a paint bucket stack.
     *
     * <p>MC 26.2 forbids an item from being both {@code durability} (built-in damage) and stackable, so the
     * paint bucket stores its remaining uses in a custom {@link DataComponentRegistry#PAINT_DURABILITY}
     * component instead of the built-in damage value. Every item in a stack shares that single component value,
     * so a plain {@code hurtAndBreak} would destroy the whole stack the moment the shared value reaches the cap.
     * Instead we consume exactly one paint bucket from the stack and reset the remainder to full uses, so the
     * player loses one bucket per "empty" rather than the entire stack (consistent with the dispenser's model).</p>
     *
     * @return {@code true} if a paint bucket was fully consumed this use (its uses ran out)
     */
    public static boolean applyWear(ItemStack stack, Player player) {
        if (player != null && player.isCreative()) {
            return false;
        }
        int uses = stack.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, MAX_USES);
        if (uses <= 1) {
            // Last use -> deduct one paint bucket, keep the rest at full uses.
            stack.shrink(1);
            if (stack.getCount() > 0) {
                stack.set(DataComponentRegistry.PAINT_DURABILITY, MAX_USES);
            }
            return true;
        } else {
            stack.set(DataComponentRegistry.PAINT_DURABILITY, uses - 1);
            return false;
        }
    }

    /**
     * Hand back one empty bucket whenever a paint bucket is fully consumed: the paint bucket "becomes"
     * an empty bucket. If the hand slot still holds (other) paint buckets the empty bucket is added to the
     * inventory (dropped if there is no room); if the hand slot is now empty it becomes an empty bucket.
     */
    public static void giveEmptyBucket(Player player, InteractionHand hand, ItemStack remaining) {
        if (player == null) {
            return;
        }
        ItemStack empty = new ItemStack(Items.BUCKET);
        if (remaining.getCount() <= 0) {
            player.setItemInHand(hand, empty);
        } else if (player.getInventory() != null) {
            if (!player.getInventory().add(empty)) {
                player.drop(empty, false);
            }
        } else {
            player.drop(empty, false);
        }
    }

    // Durability-style bar backed by the custom PAINT_DURABILITY component (built-in damage is
    // incompatible with a stackable item in MC 26.2).
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return stack.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, MAX_USES) < MAX_USES;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int uses = stack.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, MAX_USES);
        return Math.round(13.0F * uses / MAX_USES);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float ratio = stack.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, MAX_USES) / (float) MAX_USES;
        return Mth.hsvToRgb(ratio / 3.0F, 1.0F, 1.0F);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flagIn) {
        int colorValue = stack.getOrDefault(DataComponentRegistry.COLOR, -1);
        String hex = String.format("#%06X", colorValue & 0xFFFFFF);
        Component hexComponent;
        if (colorValue == -1) {
            hexComponent = Component.literal(hex);
        } else {
            hexComponent = Component.literal(hex).withStyle(style -> style.withColor(colorValue & 0xFFFFFF));
        }
        builder.accept(hexComponent);
    }

    @Override
    public InteractionResult use(Level level, Player playerIn, InteractionHand handIn) {
        if (playerIn.isShiftKeyDown() && handIn == InteractionHand.MAIN_HAND) {
            if (level.isClientSide() && ClientProxy.getClientPlayHelper() != null) {
                ClientProxy.getClientPlayHelper().openColorSelectScreen(
                    playerIn,
                    playerIn.getMainHandItem().getOrDefault(DataComponentRegistry.COLOR, -1),
                    playerIn.getMainHandItem().getOrDefault(DataComponentRegistry.RGB_SELECTED, true)
                );
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();

        // 0) Sneak + right-click on non-RGB, non-concrete block → open color screen
        if (player != null && player.isShiftKeyDown() && context.getHand() == InteractionHand.MAIN_HAND) {
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof RGBBlockEntity) && !VANILLA_CONCRETE.contains(block)) {
                if (level.isClientSide() && ClientProxy.getClientPlayHelper() != null) {
                    ClientProxy.getClientPlayHelper().openColorSelectScreen(
                        player,
                        stack.getOrDefault(DataComponentRegistry.COLOR, -1),
                        stack.getOrDefault(DataComponentRegistry.RGB_SELECTED, true)
                    );
                }
                return InteractionResult.SUCCESS;
            }
        }

        // 1) Already an RGB block → change color or copy color
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity instanceof RGBBlockEntity rgbBlockEntity) {
            if (player != null && player.isShiftKeyDown()) {
                stack.set(DataComponentRegistry.COLOR, rgbBlockEntity.getColor());
                stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgbBlockEntity.getColor()));
            } else {
                int color = stack.getOrDefault(DataComponentRegistry.COLOR, -1);
                if (player != null && !player.isCreative() && color != rgbBlockEntity.getColor()) {
                    if (applyWear(stack, player)) {
                        giveEmptyBucket(player, context.getHand(), stack);
                    }
                }
                rgbBlockEntity.setColor(color);
                level.sendBlockUpdated(pos, state, state, Block.UPDATE_ALL_IMMEDIATE);
            }
            return InteractionResult.SUCCESS;
        }

        // 2) Vanilla concrete → replace with RGB concrete
        if (VANILLA_CONCRETE.contains(block)) {
            if (level.isClientSide()) return InteractionResult.SUCCESS;

            int color = stack.getOrDefault(DataComponentRegistry.COLOR, -1);

            if (player != null && !player.isCreative()) {
                if (applyWear(stack, player)) {
                    giveEmptyBucket(player, context.getHand(), stack);
                }
            }

            BlockState oldState = level.getBlockState(pos);
            level.setBlock(pos, BlockRegistry.RGB_CONCRETE.defaultBlockState(),
                Block.UPDATE_NEIGHBORS | Block.UPDATE_INVISIBLE | Block.UPDATE_IMMEDIATE);
            if (level.getBlockEntity(pos) instanceof RGBBlockEntity newEntity) {
                newEntity.setColor(color);
            }
            level.sendBlockUpdated(pos, oldState, level.getBlockState(pos), Block.UPDATE_ALL_IMMEDIATE);
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }
}