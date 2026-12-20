package dev.codeonigiri.mekanism_bm;

import mekanism.api.Upgrade;
import mekanism.api.security.SecurityMode;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.interfaces.IRedstoneControl.RedstoneControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import wayoftime.bloodmagic.common.block.BloodMagicBlocks;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;
import wayoftime.bloodmagic.common.item.BloodMagicItems;

@GameTestHolder(MekanizedBloodMagic.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineGameTests {
    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static MachineTile place(GameTestHelper h, String id) {
        h.setBlock(POS, MekanizedBloodMagic.MACHINES.get(id).get());
        return (MachineTile) h.getBlockEntity(POS);
    }

    private static void tick(MachineTile tile, int ticks) {
        for (int i = 0; i < ticks; i++) {
            TileEntityMekanism.tickServer(tile.getLevel(), tile.getBlockPos(), tile.getBlockState(), tile);
        }
    }

    private static void power(MachineTile tile) {
        var cap = tile.getCapability(ForgeCapabilities.ENERGY, Direction.DOWN).orElseThrow(AssertionError::new);
        if (cap.receiveEnergy(2_000_000, false) == 0) throw new AssertionError("No FE input");
    }

    private static FluidStack life(int amount) {
        return new FluidStack(BloodMagicFluids.LIFE_ESSENCE_FLUID.get(), amount);
    }

    private static IFluidHandler fluids(MachineTile tile) {
        return tile.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
    }

    private static MachineTile altar(GameTestHelper h, String tier, int amount) {
        var tile = place(h, "blood_altar_factory_" + tier);
        tile.material(0).setStack(new ItemStack(BloodMagicBlocks.BLOOD_ALTAR.get()));
        power(tile);
        for (int remaining = amount; remaining > 0; remaining -= 1000) {
            int part = Math.min(remaining, 1000);
            h.assertTrue(fluids(tile).fill(life(part), FluidAction.EXECUTE) == part, "Altar inlet rejected essence");
        }
        return tile;
    }

    @GameTest(template = "empty")
    public static void processor(GameTestHelper h) {
        var tile = place(h, "blood_processor_normal");
        var water = new FluidStack(Fluids.WATER, 1000);
        h.assertTrue(fluids(tile).fill(water, FluidAction.EXECUTE) == 0, "Accepted water");
        tile.input(0).setStack(new ItemStack(Items.ROTTEN_FLESH));
        power(tile);
        var before = tile.energy().getEnergy().copy();
        tick(tile, 500);
        h.assertTrue(tile.energy().getEnergy().equals(before) && !tile.input(0).isEmpty() && tile.essence().isEmpty(), "Worked without orb");
        var orb = new ItemStack(BloodMagicItems.WEAK_BLOOD_ORB.get());
        var original = orb.copy();
        tile.catalyst().setStack(orb);
        tile.setControlType(RedstoneControl.HIGH);
        tick(tile, 10);
        h.assertTrue(tile.progress(0) == 0, "Redstone ignored");
        tile.setControlType(RedstoneControl.DISABLED);
        tick(tile, 500);
        h.assertTrue(tile.input(0).isEmpty() && tile.essence().getFluidAmount() == 250 && tile.essence().isFluidEqual(life(1)), "Incorrect yield");
        h.assertTrue(ItemStack.matches(original, tile.catalyst().getStack()), "Catalyst changed");
        var after = tile.energy().getEnergy().copy();
        tick(tile, 50);
        h.assertTrue(after.smallerThan(before) && after.equals(tile.energy().getEnergy()), "Wrong energy accounting");
        tile.essence().setStack(life(tile.essence().getCapacity() - 249));
        tile.input(0).setStack(new ItemStack(Items.ROTTEN_FLESH));
        tick(tile, 500);
        h.assertTrue(!tile.input(0).isEmpty() && tile.essence().getNeeded() == 249, "Partial production at capacity");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void independentLanes(GameTestHelper h) {
        var tile = altar(h, "basic", 2000);
        for (int i = 0; i < 3; i++) tile.input(i).setStack(new ItemStack(Items.STONE));
        tile.output(1).setStack(new ItemStack(BloodMagicItems.SLATE.get(), 64));
        tick(tile, 10);
        h.assertTrue(tile.progress(0) > 0 && tile.progress(2) > 0 && tile.progress(1) == 0, "Blocked lane stalled peers");
        tick(tile, 400);
        h.assertTrue(tile.output(0).getStack().is(BloodMagicItems.SLATE.get()) && tile.output(2).getStack().getCount() == 1
                && tile.output(1).getStack().getCount() == 64 && tile.essence().isEmpty(), "Invalid parallel output");
        tile.output(1).setEmpty();
        tick(tile, 10);
        h.assertTrue(tile.progress(1) == 0 && !tile.input(1).isEmpty(), "Overcommitted essence");
        fluids(tile).fill(life(1000), FluidAction.EXECUTE);
        tick(tile, 400);
        h.assertTrue(tile.output(1).getStack().getCount() == 1 && tile.essence().isEmpty(), "Lane failed to resume");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sharedRunesAndReservations(GameTestHelper h) {
        var tile = altar(h, "basic", 2000);
        for (int i = 0; i < 3; i++) tile.input(i).setStack(new ItemStack(Items.STONE));
        tile.material(15).setStack(new ItemStack(BloodMagicBlocks.SPEED_RUNE.get(), 7));
        tile.material(3).setStack(new ItemStack(BloodMagicBlocks.CAPACITY_RUNE.get()));
        tick(tile, 5);
        h.assertTrue(tile.altarTier() == 2 && tile.duration(0) == tile.duration(1) && tile.duration(0) < 200
                && tile.progress(0) == 5 && tile.progress(1) == 5 && tile.progress(2) == 0
                && tile.essence().getCapacity() == tile.spec().capacity() + 2000, "Rune or reservation mismatch");
        tile.material(0).setEmpty();
        tick(tile, 250);
        h.assertTrue(tile.essence().getFluidAmount() == 2000 && tile.input(0).getCount() == 1
                && tile.output(0).isEmpty(), "Dismantling consumed reserved ingredients");
        tile.material(8).setStack(new ItemStack(BloodMagicBlocks.BLOOD_ALTAR.get()));
        fluids(tile).fill(life(1000), FluidAction.EXECUTE);
        tick(tile, 2);
        for (int i = 0; i < 3; i++) h.assertTrue(tile.progress(i) > 0, "Lane did not run after reassembly: " + i);
        tick(tile, 200);
        for (int i = 0; i < 3; i++) h.assertTrue(tile.output(i).getCount() == 1 && tile.input(i).isEmpty(), "Bad output: " + i);
        h.assertTrue(tile.essence().isEmpty(), "Incorrect final shared balance");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void automaticTransfer(GameTestHelper h) {
        var tile = place(h, "blood_processor_basic");
        var to = mekanism.api.RelativeSide.RIGHT.getDirection(tile.getDirection());
        var pos = tile.getBlockPos().relative(to);
        h.getLevel().setBlockAndUpdate(pos, mekanism.common.registries.MekanismBlocks.BASIC_FLUID_TANK.getBlock().defaultBlockState());
        var tank = h.getLevel().getBlockEntity(pos).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN)
                .orElseThrow(AssertionError::new);
        var input = tile.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).orElseThrow(AssertionError::new);
        var catalyst = tile.getCapability(ForgeCapabilities.ITEM_HANDLER, tile.getDirection().getOpposite()).orElseThrow(AssertionError::new);
        var fuel = new ItemStack(mekanism.common.registries.MekanismItems.BIO_FUEL.get());
        h.assertTrue(input.insertItem(0, fuel, false).isEmpty(), "No external item input");
        catalyst.insertItem(0, new ItemStack(BloodMagicItems.WEAK_BLOOD_ORB.get()), false);
        power(tile);
        tick(tile, 150);
        h.assertTrue(tile.input(0).getCount() == 1 && tile.essence().isEmpty(), "Low-tier orb accepted");
        tile.catalyst().setStack(new ItemStack(BloodMagicItems.MAGICIAN_BLOOD_ORB.get()));
        tick(tile, 150);
        h.assertTrue(tile.input(0).isEmpty() && tile.essence().isEmpty() && tank.getFluidInTank(0).isFluidStackIdentical(life(500)),
                "Processor failed to eject Life Essence into Mekanism's tank");
        var altar = place(h, "blood_altar_factory_basic");
        int moved = net.minecraftforge.fluids.FluidUtil.tryFluidTransfer(fluids(altar), tank, 500, true).getAmount();
        h.assertTrue(moved == 500 && tank.getFluidInTank(0).isEmpty() && altar.essence().getFluidAmount() == 500,
                "Mekanism tank failed to supply the altar");
        h.succeed();
    }

    private static Player player(GameTestHelper helper) {
        var player = helper.makeMockSurvivalPlayer();
        // GameTestServer has no profile service. Populate Forge's normal login cache for Mek security.
        new net.minecraftforge.common.ForgeInternalHandler().playerLogin(
                new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(player));
        return player;
    }

    private static InteractionResult install(MachineTile tile, Player player) {
        var pos = tile.getBlockPos();
        return tile.getBlockState().use(tile.getLevel(), player, InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    @GameTest(template = "empty")
    public static void upgradeAndRecover(GameTestHelper h) {
        var tile = altar(h, "normal", 1500);
        tile.getComponent().addUpgrades(Upgrade.SPEED, 1);
        tile.getComponent().addUpgrades(Upgrade.ENERGY, 1);
        tile.input(0).setStack(new ItemStack(Items.STONE, 2));
        tile.output(0).setStack(new ItemStack(BloodMagicItems.SLATE.get(), 2));
        tick(tile, 10);
        var player = player(h);
        var installer = new ItemStack(BuiltInRegistries.ITEM.get(new ResourceLocation("mekanism", "basic_tier_installer")));
        player.setItemInHand(InteractionHand.MAIN_HAND, installer);
        tile.setOwnerUUID(player(h).getUUID());
        tile.setSecurityMode(SecurityMode.PRIVATE);
        h.assertTrue(!install(tile, player).consumesAction() && !installer.isEmpty(), "Unauthorized upgrade");
        tile.setOwnerUUID(player.getUUID());
        int progress = tile.progress(0);
        h.assertTrue(progress > 0 && install(tile, player).consumesAction() && installer.isEmpty(), "Installer failed");
        var upgraded = (MachineTile) h.getBlockEntity(POS);
        h.assertTrue(upgraded.spec().lanes() == 3 && upgraded.progress(0) == progress && upgraded.input(1).isEmpty()
                && upgraded.getSecurityMode() == SecurityMode.PRIVATE && upgraded.getComponent().getUpgrades(Upgrade.SPEED) == 1
                && upgraded.energy().getEnergy().equals(tile.energy().getEnergy()), "State lost on upgrade");
        var drop = breakMachine(h, upgraded);
        var restored = place(h, "blood_altar_factory_basic");
        restored.getBlockState().getBlock().setPlacedBy(h.getLevel(), restored.getBlockPos(), restored.getBlockState(), player, drop);
        h.assertTrue(restored.progress(0) == progress && restored.output(0).getStack().getCount() == 2, "Progress lost on placement");
        tick(restored, 400);
        h.assertTrue(restored.output(0).getStack().getCount() == 3 && restored.input(0).getStack().getCount() == 1
                && restored.altarTier() == 1 && restored.essence().getFluidAmount() == 500, "Resource loss or double spend");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dismantleInProgress(GameTestHelper h) {
        var tile = altar(h, "basic", 1500);
        tile.input(0).setStack(new ItemStack(Items.STONE, 2));
        tile.output(0).setStack(new ItemStack(BloodMagicItems.SLATE.get()));
        tick(tile, 10);
        var player = player(h);
        var inventory = player.getInventory();
        var menu = new MachineMenu(1, inventory, tile);
        player.setPos(tile.getBlockPos().above(10).getCenter());
        h.assertTrue(tile.progress(0) > 0 && !menu.clickMenuButton(player, 0), "Remote dismantling allowed");
        player.setPos(tile.getBlockPos().getCenter());
        h.assertTrue(menu.clickMenuButton(player, 0), "Dismantling refused");
        tick(tile, 1);
        h.assertTrue(tile.altarTier() == 0 && tile.progress(0) == 0 && tile.essence().getFluidAmount() == 1500
                && tile.material(0).isEmpty() && tile.input(0).isEmpty() && tile.output(0).isEmpty()
                && inventory.countItem(BloodMagicBlocks.BLOOD_ALTAR.get().asItem()) == 1
                && inventory.countItem(Items.STONE) == 2 && inventory.countItem(BloodMagicItems.SLATE.get()) == 1,
                "Dismantling lost or duplicated resources");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void autoSort(GameTestHelper h) {
        var tile = place(h, "blood_processor_ultimate");
        var player = player(h);
        player.setPos(tile.getBlockPos().getCenter());
        var menu = new MachineMenu(1, player.getInventory(), tile);
        tile.input(0).setStack(new ItemStack(Items.BONE, 19));
        tick(tile, 1);
        h.assertTrue(tile.input(0).getCount() == 19 && !tile.isSorting(), "Sorted while disabled");
        h.assertTrue(menu.clickMenuButton(player, MachineMenu.SORT), "Cannot enable sorting");
        tick(tile, 1);
        for (int i = 0; i < 9; i++) h.assertTrue(tile.input(i).getCount() == (i == 0 ? 3 : 2), "Uneven lane " + i);
        var saved = tile.saveWithoutMetadata();
        menu.clickMenuButton(player, MachineMenu.SORT);
        tile.input(8).setEmpty();
        tick(tile, 1);
        h.assertTrue(tile.input(8).isEmpty(), "Sorted after disabling");
        tile.load(saved);
        h.assertTrue(tile.isSorting(), "Lost sorting on reload");
        tile.input(8).setStack(new ItemStack(Items.ROTTEN_FLESH, 6));
        tile.input(7).setEmpty();
        tick(tile, 1);
        h.assertTrue(tile.input(8).getStack().is(Items.ROTTEN_FLESH) && tile.input(8).getCount() == 6
                && tile.input(7).getStack().is(Items.BONE), "Mixed ingredients");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void autoSortAltar(GameTestHelper h) {
        var tile = altar(h, "basic", 3000);
        tile.output(0).setStack(new ItemStack(BloodMagicItems.SLATE.get(), 64));
        tile.input(0).setStack(new ItemStack(Items.STONE, 7));
        tile.toggleSorting();
        tick(tile, 5);
        h.assertTrue(tile.input(0).isEmpty() && tile.input(1).getCount() == 4 && tile.input(2).getCount() == 3,
                "Blocked output prevented redistribution");
        int progress = tile.progress(1);
        tile.output(0).setEmpty();
        tick(tile, 1);
        h.assertTrue(tile.input(0).getCount() == 2 && tile.input(1).getCount() == 3 && tile.input(2).getCount() == 2
                && progress > 0 && tile.progress(1) > progress, "Output recovery reset processing");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void scrollLanes(GameTestHelper h) {
        var tile = altar(h, "ultimate", 1000);
        var player = player(h);
        player.setPos(tile.getBlockPos().getCenter());
        var menu = new MachineMenu(1, player.getInventory(), tile);
        var other = new MachineMenu(2, player.getInventory(), tile);
        var last = menu.getInventoryContainerSlots().stream().filter(s -> s.getInventorySlot() == tile.input(8)).findFirst().orElseThrow();
        tile.input(8).setStack(new ItemStack(Items.STONE));
        menu.clicked(last.index, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
        h.assertTrue(!last.isActive() && menu.getCarried().isEmpty(), "Hidden input was clickable");
        tick(tile, 400);
        h.assertTrue(!tile.output(8).isEmpty(), "Hidden lane stopped processing");
        h.assertTrue(!menu.clickMenuButton(player, menu.maxOffset() + 2)
                && menu.clickMenuButton(player, menu.maxOffset() + 1) && last.isActive()
                && other.firstLane() == 0, "Scroll bounds or viewer isolation failed");
        var output = menu.getInventoryContainerSlots().stream().filter(s -> s.getInventorySlot() == tile.output(8)).findFirst().orElseThrow();
        menu.clicked(output.index, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
        h.assertTrue(menu.getCarried().is(BloodMagicItems.SLATE.get()) && tile.output(8).isEmpty()
                && menu.clickMenuButton(player, 1) && !last.isActive(), "Wrong output after scrolling");
        h.succeed();
    }

    private static ItemStack breakMachine(GameTestHelper h, MachineTile tile) {
        var drops = Block.getDrops(tile.getBlockState(), h.getLevel(), tile.getBlockPos(), tile);
        h.assertTrue(drops.size() == 1, "Expected a single packed machine");
        h.setBlock(POS, Blocks.AIR);
        return drops.get(0);
    }

    @GameTest(template = "empty")
    public static void factoryCrafting(GameTestHelper h) {
        var tile = altar(h, "basic", 16000);
        var packed = breakMachine(h, tile);
        var player = player(h);
        var ingredients = net.minecraft.core.NonNullList.withSize(9, ItemStack.EMPTY);
        var level = h.getLevel();
        var target = MekanizedBloodMagic.MACHINES.get("blood_altar_factory_advanced").get();
        var recipe = level.getRecipeManager().getRecipes().stream().filter(r -> r instanceof UpgradeRecipe
                && r.getResultItem(level.registryAccess()).is(target.asItem())).map(UpgradeRecipe.class::cast).findFirst().orElseThrow();
        for (int i = 0; i < recipe.getIngredients().size(); i++) {
            var ingredient = recipe.getIngredients().get(i);
            if (!ingredient.isEmpty()) ingredients.set(i % recipe.getRecipeWidth() + 3 * (i / recipe.getRecipeWidth()),
                    ingredient.test(packed) ? packed : ingredient.getItems()[0].copy());
        }
        var grid = new TransientCraftingContainer(player.inventoryMenu, 3, 3, ingredients);
        h.assertTrue(recipe.matches(grid, level), "Packed factory cannot be crafted");
        var result = recipe.assemble(grid, level.registryAccess());
        var upgraded = place(h, "blood_altar_factory_advanced");
        target.setPlacedBy(level, upgraded.getBlockPos(), upgraded.getBlockState(), player, result);
        h.assertTrue(upgraded.material(0).getCount() == 1 && upgraded.essence().getFluidAmount() == 16000, "Factory contents lost");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void registrations(GameTestHelper h) {
        var mods = ModList.get();
        int count = 10 + (mods.isLoaded("mekanism_extras") ? 8 : 0) + (mods.isLoaded("evolvedmekanism") ? 10 : 0)
                + (mods.isLoaded("emextras") ? 8 : 0);
        var machines = MekanizedBloodMagic.MACHINES;
        h.assertTrue(machines.size() == count, "Unexpected optional tiers");
        var recipes = h.getLevel().getRecipeManager().getRecipes();
        for (var entry : machines.entrySet()) {
            var tile = place(h, entry.getKey());
            boolean craftable = recipes.stream().anyMatch(r -> r.getResultItem(h.getLevel().registryAccess()).is(entry.getValue().get().asItem()));
            h.assertTrue(craftable != tile.spec().tier().equals("creative"), "Wrong recipe availability: " + entry.getKey());
            h.assertTrue(tile.input(tile.spec().lanes() - 1).isEmpty(), "Last lane unavailable");
        }
        h.succeed();
    }
}
