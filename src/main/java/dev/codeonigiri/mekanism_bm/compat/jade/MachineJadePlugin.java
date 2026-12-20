package dev.codeonigiri.mekanism_bm.compat.jade;

import dev.codeonigiri.mekanism_bm.MachineBlock;
import dev.codeonigiri.mekanism_bm.MachineTile;
import dev.codeonigiri.mekanism_bm.MekanizedBloodMagic;
import mekanism.common.util.UnitDisplayUtils.EnergyUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin(MekanizedBloodMagic.MOD_ID)
public final class MachineJadePlugin implements IWailaPlugin, IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    private static final ResourceLocation UID = new ResourceLocation(MekanizedBloodMagic.MOD_ID, "machine");

    @Override public ResourceLocation getUid() { return UID; }
    @Override public void register(IWailaCommonRegistration registration) { registration.registerBlockDataProvider(this, MachineTile.class); }
    @Override public void registerClient(IWailaClientRegistration registration) { registration.registerBlockComponent(this, MachineBlock.class); }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        if (!(accessor.getBlockEntity() instanceof MachineTile tile)) return;
        data.putString("machine", tile.spec().id());
        data.putInt("lanes", tile.spec().lanes());
        int[] lanes = new int[tile.spec().lanes() * 3];
        for (int i = 0; i < tile.spec().lanes(); i++) {
            lanes[i * 3] = tile.status(i);
            lanes[i * 3 + 1] = tile.progress(i);
            lanes[i * 3 + 2] = tile.duration(i);
        }
        data.putIntArray("lanes_data", lanes);
        data.put("essence", tile.essence().getFluid().writeToNBT(new CompoundTag()));
        data.putInt("essence_capacity", tile.essence().getCapacity());
        data.putLong("energy", EnergyUnit.FORGE_ENERGY.convertToAsLong(tile.energy().getEnergy()));
        data.putLong("energy_capacity", EnergyUnit.FORGE_ENERGY.convertToAsLong(tile.energy().getMaxEnergy()));
        if (tile.spec().processor()) {
            data.put("feed", tile.feed().getFluid().writeToNBT(new CompoundTag()));
            data.putString("feed_name", tile.feed().getFluid().isEmpty() ? "" : tile.feed().getFluid().getDisplayName().getString());
            data.putInt("feed_capacity", tile.feed().getCapacity());
        }
        if (tile.spec().altar()) data.putInt("altar_tier", tile.altarTier());
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains("machine")) return;
        if (data.contains("energy")) tooltip.add(Component.translatableWithFallback("jade.mekanism_bm.energy", "Energy: %s / %s FE",
                data.getLong("energy"), data.getLong("energy_capacity")));
        tooltip.add(Component.translatableWithFallback("jade.mekanism_bm.essence", "Life Essence: %s / %s mB",
                data.getCompound("essence").getInt("Amount"), data.getInt("essence_capacity")));
        if (!data.getString("feed_name").isEmpty()) tooltip.add(Component.translatableWithFallback("jade.mekanism_bm.feed", "%s: %s / %s mB",
                data.getString("feed_name"), data.getCompound("feed").getInt("Amount"), data.getInt("feed_capacity")));
        if (data.contains("altar_tier")) tooltip.add(Component.translatableWithFallback("jade.mekanism_bm.altar_tier", "Altar tier: %s", data.getInt("altar_tier")));
        int[] lanes = data.getIntArray("lanes_data");
        int count = data.getInt("lanes");
        for (int i = 0; i < count; i++) {
            int status = lanes[i * 3];
            int progress = lanes[i * 3 + 1];
            int duration = lanes[i * 3 + 2];
            if (status == 0 && count > 4) continue;
            tooltip.add(Component.translatableWithFallback("jade.mekanism_bm.lane", "Lane %s: %s (%s / %s ticks)", i + 1,
                    Component.translatableWithFallback("gui.mekanism_bm.status." + status, "Status " + status),
                    progress, duration));
        }
    }
}
