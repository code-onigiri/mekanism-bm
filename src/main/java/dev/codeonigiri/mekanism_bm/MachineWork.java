package dev.codeonigiri.mekanism_bm;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import mekanism.common.lib.inventory.HashedItem;
import java.util.Arrays;
import mekanism.api.Action;
import mekanism.api.AutomationType;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.util.MekanismUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;
import wayoftime.bloodmagic.common.item.BloodMagicItems;
import wayoftime.bloodmagic.common.item.IBloodOrb;
import wayoftime.bloodmagic.recipe.RecipeBloodAltar;

final class MachineWork {
    private static final int IDLE = 0, RUNNING = 1, ESSENCE = 2, OUTPUT = 3, ENERGY = 4, TIER = 5, ORB = 6;
    private final MachineTile tile;
    private final int[] ticks, duration, status, reserved, charge;
    private final ItemStack[] inputs;
    private final RecipeBloodAltar[] recipes;
    private final int[] runes = new int[6], tier = new int[1];
    private boolean dirty = true;
    private int available, feed;

    MachineWork(MachineTile tile) {
        this.tile = tile;
        int n = tile.spec().lanes();
        ticks = new int[n];
        duration = new int[n];
        status = new int[n];
        reserved = new int[n];
        charge = new int[n];
        inputs = new ItemStack[n];
        Arrays.fill(inputs, ItemStack.EMPTY);
        recipes = new RecipeBloodAltar[n];
    }

    void invalidateSetup() { dirty = true; }

    void reset() {
        Arrays.fill(inputs, ItemStack.EMPTY);
        Arrays.fill(recipes, null);
        Arrays.fill(ticks, 0);
        Arrays.fill(duration, 0);
        Arrays.fill(reserved, 0);
        Arrays.fill(status, IDLE);
        Arrays.fill(charge, 0);
        refreshSetup();
    }

    private void refreshSetup() {
        var setup = AltarLogic.inspect(tile);
        tier[0] = setup.tier();
        runes[0] = setup.speed();
        runes[1] = setup.capacity();
        runes[2] = setup.displacement();
        runes[3] = setup.charging();
        runes[4] = setup.sacrifice();
        runes[5] = setup.selfSacrifice();
        dirty = false;
    }

    void sortInventory() {
        var groups = new LinkedHashMap<HashedItem, ArrayList<Integer>>();
        for (int i = 0; i < ticks.length; i++) {
            var stack = tile.input(i).getStack();
            if (!stack.isEmpty()) groups.computeIfAbsent(HashedItem.create(stack), key -> new ArrayList<>()).add(i);
        }
        for (var group : groups.entrySet()) {
            var item = group.getKey();
            var recipe = tile.spec().altar() ? AltarLogic.recipe(tile.getLevel(), item.getInternalStack()) : null;
            if (tile.spec().altar() && recipe == null) continue;
            var targets = new ArrayList<Integer>(ticks.length);
            int total = 0, movable = 0;
            for (int lane : group.getValue()) {
                int count = tile.input(lane).getCount();
                if (acceptsOutput(lane, recipe)) {
                    targets.add(lane);
                    total += count;
                } else {
                    movable += count - pinned(lane);
                }
            }
            // Existing jobs keep their lane; only idle, compatible lanes can join the group.
            for (int i = 0; i < ticks.length && targets.size() < total + movable; i++) {
                if (tile.input(i).isEmpty() && pinned(i) == 0 && acceptsOutput(i, recipe)) targets.add(i);
            }
            if (targets.isEmpty()) continue;
            int space = targets.size() * item.getMaxStackSize() - total;
            for (int lane : group.getValue()) {
                if (space <= 0 || movable == 0) break;
                if (acceptsOutput(lane, recipe)) continue;
                var source = tile.input(lane);
                int moved = source.shrinkStack(Math.min(space, source.getCount() - pinned(lane)), Action.EXECUTE);
                total += moved;
                space -= moved;
                movable -= moved;
            }
            int each = total / targets.size(), extra = total % targets.size();
            for (int lane : targets) {
                var slot = tile.input(lane);
                int count = each + (extra-- > 0 ? 1 : 0);
                if (slot.isEmpty()) slot.setStack(item.createStack(count));
                else if (slot.getCount() != count) slot.setStackSize(count, Action.EXECUTE);
            }
        }
    }

    private int pinned(int lane) {
        return (ticks[lane] > 0 || reserved[lane] > 0)
                && ItemStack.isSameItemSameTags(inputs[lane], tile.input(lane).getStack()) ? 1 : 0;
    }

    private boolean acceptsOutput(int lane, RecipeBloodAltar recipe) {
        return recipe == null || tile.output(lane).insertItem(recipe.getOutput(), Action.SIMULATE, AutomationType.INTERNAL).isEmpty();
    }

    boolean tick() {
        boolean altar = tile.spec().altar();
        if (altar && dirty) refreshSetup();
        int orb = altar ? 0 : ProcessorLogic.orbTier(tile.catalyst().getStack());
        available = altar ? tile.essence().getFluidAmount() : tile.essence().getNeeded();
        feed = altar ? 0 : tile.feed().getFluidAmount();
        // Reservations stay in the original tanks. Existing jobs have priority over new ones.
        for (int i = 0; i < ticks.length; i++) {
            ItemStack input = tile.input(i).getStack();
            if (!ItemStack.isSameItemSameTags(inputs[i], input)) {
                inputs[i] = input.copyWithCount(1);
                recipes[i] = null;
                ticks[i] = reserved[i] = 0;
            }
            if (reserved[i] > 0) {
                if (reserved[i] > available || (!altar && input.isEmpty() && feed < 100)) {
                    reserved[i] = 0;
                } else {
                    available -= reserved[i];
                    if (!altar && input.isEmpty()) feed -= 100;
                }
            }
        }
        boolean active = false;
        for (int i = 0; i < ticks.length; i++) {
            status[i] = altar ? altar(i) : process(i, orb);
            active |= status[i] == RUNNING;
        }
        return active;
    }

    private int process(int i, int orb) {
        boolean liquid = inputs[i].isEmpty();
        if (liquid && tile.feed().getFluidAmount() < 100) return IDLE;
        int amount = liquid ? ProcessorLogic.fluidYield(tile.feed().getFluid(), orb) : ProcessorLogic.yieldFor(inputs[i], orb);
        if (amount == 0) return ORB;
        boolean newFeed = liquid && reserved[i] == 0;
        if (newFeed && feed < 100) return IDLE;
        if (!reserve(i, amount)) return OUTPUT;
        if (newFeed) feed -= 100;
        int result = advance(i, 100);
        if (result != IDLE) return result;
        if (liquid) {
            tile.feed().shrinkStack(100, Action.EXECUTE);
            tile.requestSort();
        } else tile.input(i).shrinkStack(1, Action.EXECUTE);
        var tank = tile.essence();
        if (tank.isEmpty()) tank.setStack(new FluidStack(BloodMagicFluids.LIFE_ESSENCE_FLUID.get(), amount));
        else tank.growStack(amount, Action.EXECUTE);
        return RUNNING;
    }

    private int altar(int i) {
        if (inputs[i].isEmpty()) {
            if (charge[i] < runes[3] * 10) {
                charge[i]++;
                tile.setChanged();
            }
            return IDLE;
        }
        var recipe = recipes[i];
        if (recipe == null || tile.getLevel().getRecipeManager().byKey(recipe.getId()).orElse(null) != recipe) {
            recipes[i] = recipe = AltarLogic.recipe(tile.getLevel(), inputs[i]);
        }
        if (recipe == null || tier[0] <= recipe.getMinimumTier()) {
            reserved[i] = 0;
            return TIER;
        }
        ItemStack output = recipe.getOutput();
        var slot = tile.output(i);
        if (!slot.insertItem(output, Action.SIMULATE, AutomationType.INTERNAL).isEmpty()) return OUTPUT;
        int cost = recipe.getSyphon();
        if (!reserve(i, cost)) return ESSENCE;
        int bonus = output.is(BloodMagicItems.DAGGER_OF_SACRIFICE.get()) ? runes[4]
                : output.getItem() instanceof IBloodOrb ? runes[5] : 0;
        double rate = Math.max(1, recipe.getConsumeRate()) * (1 + 0.2 * runes[0] + 0.1 * bonus);
        int result = advance(i, (int) Math.ceil(cost / rate));
        if (result != IDLE) return result;
        tile.essence().shrinkStack(cost, Action.EXECUTE);
        tile.input(i).shrinkStack(1, Action.EXECUTE);
        slot.insertItem(output.copy(), Action.EXECUTE, AutomationType.INTERNAL);
        return RUNNING;
    }

    private boolean reserve(int i, int amount) {
        if (reserved[i] != amount) {
            available += reserved[i];
            reserved[i] = 0;
            if (amount > available) return false;
            reserved[i] = amount;
            available -= amount;
        }
        return true;
    }

    private int advance(int i, int baseTicks) {
        var energy = tile.energy();
        var cost = energy.getEnergyPerTick();
        if (energy.getEnergy().smallerThan(cost)) return ENERGY;
        duration[i] = Math.max(1, MekanismUtils.getTicks(tile, baseTicks));
        energy.extract(cost, Action.EXECUTE, AutomationType.INTERNAL);
        if (charge[i] > 0 && runes[3] > 0) {
            charge[i]--;
            ticks[i]++;
        }
        if (++ticks[i] < duration[i]) return RUNNING;
        ticks[i] = reserved[i] = 0;
        return IDLE;
    }

    void save(CompoundTag tag) {
        for (int i = 0; i < ticks.length; i++) {
            if (ticks[i] == 0 && charge[i] == 0 && reserved[i] == 0) continue;
            var lane = new CompoundTag();
            lane.putInt("Progress", ticks[i]);
            lane.putInt("Duration", duration[i]);
            lane.putInt("Reserved", reserved[i]);
            lane.putInt("Charge", charge[i]);
            if (!inputs[i].isEmpty()) lane.put("Input", inputs[i].save(new CompoundTag()));
            tag.put("Lane" + i, lane);
        }
    }

    void load(CompoundTag tag) {
        dirty = true;
        for (int i = 0; i < ticks.length; i++) {
            var lane = tag.getCompound("Lane" + i);
            ticks[i] = lane.getInt("Progress");
            duration[i] = lane.getInt("Duration");
            reserved[i] = lane.getInt("Reserved");
            charge[i] = lane.getInt("Charge");
            inputs[i] = lane.contains("Input") ? ItemStack.of(lane.getCompound("Input")) : ItemStack.EMPTY;
            recipes[i] = null;
        }
    }

    void track(MekanismContainer container) {
        container.trackArray(ticks);
        container.trackArray(duration);
        container.trackArray(status);
        if (tile.spec().altar()) {
            container.trackArray(runes);
            container.trackArray(tier);
        }
    }

    int progress(int i) { return ticks[i]; }
    int duration(int i) { return duration[i]; }
    int status(int i) { return status[i]; }
    int altarTier() { return tier[0]; }
    int[] runeInfo() { return runes; }
}
