package pageqwq.colorbmc.block.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import pageqwq.colorbmc.map.MapExactColorCache;
import pageqwq.colorbmc.util.Color;
import pageqwq.colorbmc.util.network.packets.EasyPlacePaintPayload;
import pageqwq.colorbmc.util.registries.BlockEntityRegistry;
import pageqwq.colorbmc.util.registries.DataComponentRegistry;

/**
 * Stores the exact colour of one RGB block.
 *
 * <p>Deliberately does <em>not</em> influence vanilla's map colour computation: the block keeps whatever
 * static map colour its block properties define, and the exact colour reaches maps only through the
 * dedicated map pipeline (server-computed colors pushed to the client, which overlays those pixels). If
 * that pipeline ever fails to deliver, the map shows the plain block colour — an obvious, easy to spot
 * symptom — instead of a plausible-looking approximation that hides the problem.</p>
 */
public class RGBBlockEntity extends BlockEntity {
    private int color = -1;
    // Set when this block entity is created by loading NBT (world save / schematic). While true, the
    // color carried by that NBT must win over any item-derived color, so that external tools (e.g.
    // Litematica) place the correct per-block color instead of collapsing to one cached item color.
    private boolean loadedFromNbt = false;

    public RGBBlockEntity(BlockPos pos, BlockState state) {
        super(BlockEntityRegistry.RGB, pos, state);
    }

    public void setColor(int color) {
        this.color = new Color(color).getRGB();
        setChanged();
        // Painting an existing block changes no block state at all, so vanilla never re-scans the map for
        // it and the map would keep showing the old colour. Report the recolour to the map pipeline so it
        // can patch the pixel without waiting for a world re-scan.
        MapExactColorCache.noteRecolor(this.level, this.getBlockPos(), this.color);
    }

    public int getColor() {
        return color;
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);

        // A pending easy-place request for this exact position is the schematic's own colour, so it wins
        // over whatever the placed item carried. Reading it here (instead of repainting on a later tick)
        // means the block is created with its final colour and never flashes the item's colour first.
        if (this.level != null && !this.level.isClientSide()) {
            int requested = EasyPlacePaintPayload.pendingColorAt(this.level, this.getBlockPos());
            if (requested != -1) {
                this.color = requested;
                return;
            }
        }

        // If this block entity was produced by loading NBT (world save / Litematica schematic), the
        // color already embedded in that NBT is the authoritative per-block color. Do NOT let the
        // (possibly cached / default) item color overwrite it — that is exactly what made easy place
        // collapse every block to one fixed color before.
        if (this.loadedFromNbt) {
            return;
        }
        int color = components.getOrDefault(DataComponentRegistry.COLOR, -1);
        if (color == -1) {
            // Fallback for external mods/loaders that preserve the vanilla dyed_color
            // component (which collectImplicitComponents also writes) but not our custom one.
            DyedItemColor dyed = components.get(DataComponents.DYED_COLOR);
            color = dyed != null ? dyed.rgb() : -1;
        }
        this.color = color;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        builder.set(DataComponentRegistry.COLOR, this.color);
        builder.set(DataComponents.DYED_COLOR, new DyedItemColor(this.color));
    }

    @Override
    public void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("color", color);
    }

    @Override
    public void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.color = input.getIntOr("color", -1);
        this.loadedFromNbt = true;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider provider) {
        CompoundTag tag = super.getUpdateTag(provider);
        tag.putInt("color", color);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}