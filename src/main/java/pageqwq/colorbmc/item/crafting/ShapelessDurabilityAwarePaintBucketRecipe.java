package pageqwq.colorbmc.item.crafting;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import pageqwq.colorbmc.item.PaintBucketItem;
import pageqwq.colorbmc.item.RGBBlockItem;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;
import pageqwq.colorbmc.util.registries.RecipeSerializerRegistry;

import java.util.List;

public class ShapelessDurabilityAwarePaintBucketRecipe extends ShapelessRecipe {
    private final ItemStackTemplate result;
    private final List<Ingredient> ingredients;

    public static final MapCodec<ShapelessDurabilityAwarePaintBucketRecipe> CODEC = RecordCodecBuilder.mapCodec(
        instance -> instance.group(
            CraftingBookCategory.CODEC.fieldOf("category").orElse(CraftingBookCategory.MISC).forGetter(o -> o.category()),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(o -> o.result),
            Ingredient.CODEC.listOf(1, 9).fieldOf("ingredients").forGetter(o -> o.ingredients)
        ).apply(instance, ShapelessDurabilityAwarePaintBucketRecipe::new)
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, ShapelessDurabilityAwarePaintBucketRecipe> STREAM_CODEC =
        StreamCodec.composite(
            CraftingBookCategory.STREAM_CODEC, o -> o.category(),
            ItemStackTemplate.STREAM_CODEC, o -> o.result,
            Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list()), o -> o.ingredients,
            ShapelessDurabilityAwarePaintBucketRecipe::new
        );

    public ShapelessDurabilityAwarePaintBucketRecipe(CraftingBookCategory category, ItemStackTemplate result, List<Ingredient> ingredients) {
        super(new Recipe.CommonInfo(false), new CraftingRecipe.CraftingBookInfo(category, ""), result, ingredients);
        this.result = result;
        this.ingredients = ingredients;
    }

    @SuppressWarnings("unchecked")
    @Override
    public RecipeSerializer<ShapelessRecipe> getSerializer() {
        return (RecipeSerializer<ShapelessRecipe>) (RecipeSerializer<?>) RecipeSerializerRegistry.SHAPELESS_DURABILITY_AWARE;
    }

    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
        NonNullList<ItemStack> nonnulllist = NonNullList.withSize(input.size(), ItemStack.EMPTY);

        // One durability point per produced block: an 8-block batch costs 8 uses, a single
        // block costs 1. This keeps "batch crafting" from being a free way to paint blocks.
        int cost = Math.max(1, this.assemble(input).getCount());

        for (int i = 0; i < nonnulllist.size(); i++) {
            ItemStack item = input.getItem(i);
            if (!(item.getItem() instanceof PaintBucketItem)) {
                continue;
            }

            int uses = item.getOrDefault(DataComponentRegistry.PAINT_DURABILITY, PaintBucketItem.MAX_USES);
            int left = uses - cost;

            if (left > 0) {
                // Update the stack still sitting in the crafting grid and hand back a single bucket
                // carrying those *same* components. Vanilla takes one item out of the slot and then
                // puts the remainder back: because the components now match, that remainder merges
                // into the slot. Returning a full-stack copy with a *different* durability (the old
                // behaviour) never merged, so vanilla dropped the copy into the player's inventory
                // while the grid kept its own buckets — which duplicated paint buckets on every
                // craft and left the durability untouched.
                item.set(DataComponentRegistry.PAINT_DURABILITY, left);
                ItemStack keep = item.copy();
                keep.setCount(1);
                nonnulllist.set(i, keep);
            } else {
                // Paint ran out: this craft consumes one bucket from the stack, the rest refill,
                // and the consumed bucket comes back as an empty bucket.
                item.set(DataComponentRegistry.PAINT_DURABILITY, PaintBucketItem.MAX_USES);
                nonnulllist.set(i, new ItemStack(Items.BUCKET));
            }
        }

        return nonnulllist;
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        int color = 0;
        for (int i = 0; i < input.size(); i++) {
            if (input.getItem(i).getItem() instanceof PaintBucketItem) {
                color = input.getItem(i).getOrDefault(DataComponentRegistry.COLOR, -1);
                break;
            }
        }
        ItemStack result = super.assemble(input);
        result.set(DataComponentRegistry.COLOR, color);
        result.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new DyedItemColor(color));
        // NOTE: deliberately no PAINT_DURABILITY on the result — that component belongs to paint
        // buckets only. Writing it onto the produced blocks made them a different item stack than
        // freshly mined/crafted ones (and hinted the bucket logic at non-bucket items).
        return result;
    }
}