package dev.codeonigiri.mekanism_bm;

import mekanism.common.registries.MekanismItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;
import wayoftime.bloodmagic.common.item.IBloodOrb;

public final class ProcessorLogic {
    private static final TagKey<Fluid> BIOFUEL = FluidTags.create(new ResourceLocation("forge", "biofuel"));
    private static final TagKey<Fluid> COMMON_BIOFUEL = FluidTags.create(new ResourceLocation("c", "biofuel"));

    private ProcessorLogic() {}

    public static int orbTier(ItemStack stack) {
        return stack.getItem() instanceof IBloodOrb orb ? orb.getOrb(stack).getTier() : 0;
    }

    public static int yieldFor(ItemStack input, int tier) {
        if (tier < 1 || input.isEmpty()) return 0;
        if (input.is(Items.ROTTEN_FLESH)) return 250;
        if (input.is(Items.BONE)) return 100;
        if (tier < 2) return 0;
        if (input.is(Items.COD) || input.is(Items.SALMON) || input.is(Items.TROPICAL_FISH) || input.is(Items.PUFFERFISH)) return 200;
        if (input.is(Items.BEEF) || input.is(Items.PORKCHOP) || input.is(Items.CHICKEN) || input.is(Items.MUTTON) || input.is(Items.RABBIT)) return 250;
        return tier >= 3 && input.is(MekanismItems.BIO_FUEL.get()) ? 500 : 0;
    }

    public static int fluidYield(FluidStack input, int tier) {
        if (tier < 3 || input.isEmpty()) return 0;
        var fluid = input.getFluid();
        if (fluid == BloodMagicFluids.LIFE_ESSENCE_FLUID.get() || fluid == BloodMagicFluids.LIFE_ESSENCE_FLUID_FLOWING.get()) return 0;
        String path = fluid.builtInRegistryHolder().key().location().getPath();
        if (path.equals("mob_essence")) return tier >= 4 ? 750 : 0;
        return path.equals("bioethanol") || path.equals("bio_fuel") || path.equals("biofuel")
                || fluid.is(BIOFUEL) || fluid.is(COMMON_BIOFUEL) ? 500 : 0;
    }

    public static boolean accepts(FluidStack input) { return fluidYield(input, 4) > 0; }
}
