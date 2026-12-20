package dev.codeonigiri.mekanism_bm;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import wayoftime.bloodmagic.altar.AltarTier;
import wayoftime.bloodmagic.altar.ComponentType;
import wayoftime.bloodmagic.common.block.BloodMagicBlocks;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;
import wayoftime.bloodmagic.impl.BloodMagicAPI;
import wayoftime.bloodmagic.recipe.RecipeBloodAltar;

@GameTestHolder(MekanizedBloodMagic.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BloodMagicGameTests {
    @GameTest(template = "empty")
    public static void altar(GameTestHelper helper) {
        var recipe = (RecipeBloodAltar) helper.getLevel().getRecipeManager()
                .byKey(new ResourceLocation("bloodmagic", "altar/slate")).orElseThrow();
        helper.assertTrue(recipe.getInput().test(Items.STONE.getDefaultInstance()), "Slate must accept stone");
        helper.assertTrue(recipe.getSyphon() == 1000, "Unexpected slate cost");

        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, BloodMagicBlocks.BLOOD_ALTAR.get());
        var tank = helper.getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)
                .orElseThrow(() -> new AssertionError("No altar fluid handler"));
        var essence = new FluidStack(BloodMagicFluids.LIFE_ESSENCE_FLUID.get(), recipe.getSyphon());
        helper.assertTrue(tank.fill(essence, FluidAction.EXECUTE) == essence.getAmount(), "Altar rejected Life Essence");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void altarTierOrderAndRuneEffects(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, MekanizedBloodMagic.MACHINES.get("blood_altar_factory_normal").get());
        MachineTile tile = (MachineTile) helper.getBlockEntity(pos);
        add(tile, BloodMagicBlocks.BLOOD_ALTAR.get().asItem(), 1);
        helper.assertTrue(AltarLogic.inspect(tile).tier() == 1, "Altar alone must be tier one");

        for (int tier = 2; tier <= AltarTier.MAXTIERS; tier++) {
            AltarTier altarTier = AltarTier.values()[tier - 1];
            int runes = count(altarTier, ComponentType.BLOODRUNE)
                    - (tier == 2 ? 0 : count(AltarTier.values()[tier - 2], ComponentType.BLOODRUNE));
            add(tile, BloodMagicBlocks.BLANK_RUNE.get().asItem(), runes);
            for (ComponentType type : ComponentType.values()) {
                if (type == ComponentType.BLOODRUNE) continue;
                int delta = count(altarTier, type) - (tier == 2 ? 0 : count(AltarTier.values()[tier - 2], type));
                Item component = type == ComponentType.NOTAIR ? Items.STONE_BRICKS : componentItem(type);
                if (delta > 0 && component != Items.AIR) add(tile, component, delta);
            }
            helper.assertTrue(AltarLogic.inspect(tile).tier() == Math.min(tier, 5), "Unexpected altar tier at step " + tier);
        }

        BlockPos runePos = new BlockPos(2, 1, 1);
        helper.setBlock(runePos, MekanizedBloodMagic.MACHINES.get("blood_altar_factory_normal").get());
        MachineTile runes = (MachineTile) helper.getBlockEntity(runePos);
        add(runes, Items.STONE_BRICKS, count(AltarTier.THREE, ComponentType.NOTAIR));
        add(runes, BloodMagicBlocks.SPEED_RUNE.get().asItem(), 2);
        add(runes, BloodMagicBlocks.SPEED_RUNE_2.get().asItem(), 2);
        add(runes, BloodMagicBlocks.ACCELERATION_RUNE.get().asItem(), 1);
        add(runes, BloodMagicBlocks.CAPACITY_RUNE.get().asItem(), 3);
        add(runes, BloodMagicBlocks.CAPACITY_RUNE_2.get().asItem(), 2);
        add(runes, BloodMagicBlocks.DISPLACEMENT_RUNE.get().asItem(), 4);
        add(runes, BloodMagicBlocks.CHARGING_RUNE.get().asItem(), 5);
        add(runes, BloodMagicBlocks.SACRIFICE_RUNE.get().asItem(), 6);
        add(runes, BloodMagicBlocks.SELF_SACRIFICE_RUNE.get().asItem(), 3);
        add(runes, Items.GLOWSTONE, 4);
        add(runes, BloodMagicBlocks.BLOOD_ALTAR.get().asItem(), 1);
        var setup = AltarLogic.inspect(runes);
        helper.assertTrue(setup.tier() == 3 && setup.speed() == 7 && setup.capacity() == 7 && setup.displacement() == 4
                && setup.charging() == 5 && setup.sacrifice() == 6 && setup.selfSacrifice() == 3,
                "Rune item stacks must configure their altar effects");
        helper.succeed();
    }

    private static int count(AltarTier tier, ComponentType type) {
        return (int) tier.getAltarComponents().stream().filter(component -> component.getComponent() == type).count();
    }

    private static Item componentItem(ComponentType type) {
        return BloodMagicAPI.INSTANCE.getComponentStates(type).stream().map(BlockState::getBlock)
                .map(block -> block.asItem()).filter(item -> item != Items.AIR).findFirst().orElse(Items.AIR);
    }

    private static void add(MachineTile tile, Item item, int amount) {
        for (int slot = 0; amount > 0 && slot < 16; slot++) {
            ItemStack existing = tile.material(slot).getStack();
            if (!existing.isEmpty() && existing.getItem() != item) continue;
            int added = Math.min(amount, item.getDefaultInstance().getMaxStackSize() - existing.getCount());
            if (added > 0) {
                ItemStack stack = existing.copy();
                if (stack.isEmpty()) stack = new ItemStack(item, added);
                else stack.grow(added);
                tile.material(slot).setStack(stack);
                amount -= added;
            }
        }
        if (amount != 0) throw new AssertionError("Altar materials do not fit in 16 slots: " + item);
    }
}
