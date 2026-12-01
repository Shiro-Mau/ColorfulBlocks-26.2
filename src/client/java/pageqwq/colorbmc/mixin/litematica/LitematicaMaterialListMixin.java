package pageqwq.colorbmc.mixin.litematica;

import fi.dy.masa.litematica.materials.MaterialListBase;
import fi.dy.masa.litematica.materials.MaterialListEntry;
import fi.dy.masa.litematica.materials.MaterialListSchematic;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.malilib.util.data.tag.CompoundData;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pageqwq.colorbmc.util.registries.BlockRegistry;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits Litematica's material list into one entry per concrete colour.
 *
 * <p>Litematica builds its list from a {@code BlockState -> count} map and every ColorBlocks RGB
 * block shares a single block state (the exact colour lives in the block entity, not the state), so
 * a whole map-art blueprint collapses into one generic "concrete" line. After Litematica has built
 * the list we read the per-position tile-entity {@code color} values out of the schematic and add a
 * separate, properly tinted entry for each distinct colour.</p>
 *
 * <p>Two Mixin details matter here:</p>
 * <ul>
 *   <li>{@code remap = false} — Litematica ships with named (Mojang) mappings, so the injected method
 *       name must be matched literally. With Mixin's default remapping it was translated to an
 *       intermediary name that does not exist in the Litematica jar ("No refMap loaded").</li>
 *   <li>The list accessors ({@code getMaterialsAll}, {@code setMaterialListEntries},
 *       {@code refreshPreFilteredList}) are declared on the <em>parent</em> {@link MaterialListBase},
 *       and Mixin does not resolve {@code @Shadow} members through the superclass — shadowing them
 *       failed with "was not located in the target class". Since they are public, a plain cast to
 *       the parent class is used instead.</li>
 * </ul>
 */
@Mixin(value = MaterialListSchematic.class, remap = false)
public abstract class LitematicaMaterialListMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("ColorBlocksLitematica");

    @Shadow @Final private LitematicaSchematic schematic;

    @Inject(method = "reCreateMaterialList", at = @At("TAIL"), remap = false)
    private void rgbblocks$splitColors(CallbackInfo ci) {
        try {
            if (this.schematic == null) {
                return;
            }

            MaterialListBase self = (MaterialListBase) (Object) this;
            List<MaterialListEntry> entries = new ArrayList<>(self.getMaterialsAll());

            // Cheap early-out: Litematica has already collapsed every ColorBlocks block into a single
            // entry, so if that entry is absent the schematic contains none of them — no need to walk
            // every tile entity of a (possibly huge) schematic.
            if (entries.stream().noneMatch(entry -> rgbblocks$isColorBlocksBlock(entry.getStack()))) {
                return;
            }

            Map<Integer, Integer> counts = rgbblocks$countColors(this.schematic);
            if (counts.isEmpty()) {
                return;
            }

            // Drop the generic merged ColorBlocks line (it carries no dyed colour).
            entries.removeIf(entry -> {
                ItemStack stack = entry.getStack();
                return stack.getItem() == BlockRegistry.RGB_CONCRETE.asItem()
                        && !stack.has(DataComponents.DYED_COLOR);
            });

            Map<Integer, Integer> available = rgbblocks$countAvailable();

            for (Map.Entry<Integer, Integer> entry : counts.entrySet()) {
                int color = entry.getKey();
                int total = entry.getValue();
                int have = available.getOrDefault(color, 0);

                ItemStack stack = new ItemStack(BlockRegistry.RGB_CONCRETE.asItem());
                stack.set(DataComponentRegistry.COLOR, color);
                stack.set(DataComponents.DYED_COLOR, new DyedItemColor(color));
                stack.set(DataComponents.CUSTOM_NAME, Component.literal("#" + String.format("%06X", color)));

                entries.add(new MaterialListEntry(stack, total, Math.max(0, total - have), 0, have));
            }

            self.setMaterialListEntries(entries);
            self.refreshPreFilteredList();

            LOGGER.info("[ColorBlocks] Split Litematica material list into {} colours", counts.size());
        } catch (Throwable t) {
            // Never break Litematica's own material list if something unexpected happens.
            LOGGER.error("[ColorBlocks] Failed to split Litematica material list", t);
        }
    }

    /** @return true when the stack is one of the ColorBlocks blocks the schematic stores */
    private static boolean rgbblocks$isColorBlocksBlock(ItemStack stack) {
        return stack.getItem() == BlockRegistry.RGB_CONCRETE.asItem()
                || stack.getItem() == BlockRegistry.RGB_GLOWING_CONCRETE.asItem();
    }

    /** Counts how often each concrete colour appears in the schematic's tile entities. */
    private static Map<Integer, Integer> rgbblocks$countColors(LitematicaSchematic schematic) {
        Map<Integer, Integer> counts = new HashMap<>();

        Map<?, ?> regions = schematic.getAreaPositions();
        if (regions == null || regions.isEmpty()) {
            return counts;
        }

        for (Object key : regions.keySet()) {
            if (!(key instanceof String regionName)) {
                continue;
            }
            Map<?, ?> tileEntities = schematic.getBlockEntityMapForRegion(regionName);
            if (tileEntities == null) {
                continue;
            }
            for (Object value : tileEntities.values()) {
                if (!(value instanceof CompoundData data)) {
                    continue;
                }
                if (!"colorblockmc:rgb".equals(data.getString("id"))) {
                    continue;
                }
                int color = data.getInt("color");
                if (color == -1) {
                    continue;
                }
                counts.merge(color & 0xFFFFFF, 1, Integer::sum);
            }
        }

        return counts;
    }

    /** Counts the matching concrete the player already carries, so "missing" stays meaningful. */
    private static Map<Integer, Integer> rgbblocks$countAvailable() {
        Map<Integer, Integer> available = new HashMap<>();

        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return available;
        }

        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() != BlockRegistry.RGB_CONCRETE.asItem()
                    && stack.getItem() != BlockRegistry.RGB_GLOWING_CONCRETE.asItem()) {
                continue;
            }
            int color = stack.getOrDefault(DataComponentRegistry.COLOR, -1);
            if (color == -1) {
                continue;
            }
            available.merge(color & 0xFFFFFF, stack.getCount(), Integer::sum);
        }

        return available;
    }
}