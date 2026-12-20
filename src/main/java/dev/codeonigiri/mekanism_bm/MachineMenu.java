package dev.codeonigiri.mekanism_bm;

import dev.codeonigiri.mek_tier_lib.client.FactoryScrollLayout;
import mekanism.api.Action;
import mekanism.api.security.ISecurityUtils;
import mekanism.common.inventory.container.tile.MekanismTileContainer;
import mekanism.common.inventory.container.slot.ContainerSlotType;
import mekanism.common.inventory.container.slot.IVirtualSlot;
import mekanism.common.inventory.container.slot.InventoryContainerSlot;
import mekanism.common.inventory.slot.BasicInventorySlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

public final class MachineMenu extends MekanismTileContainer<MachineTile> {
    public static final int SORT = 127;

    public MachineMenu(int id, Inventory inventory, MachineTile tile) {
        super(MekanizedBloodMagic.MENU, id, inventory, tile);
        // Shift-click recipe blocks into lanes before considering the general-purpose altar materials.
        if (tile.spec().altar() && tile.spec().lanes() > 1) {
            inventoryContainerSlots.sort(java.util.Comparator.comparing(slot -> slot.getSlotType() == ContainerSlotType.EXTRA));
        }
    }

    private int firstLane;

    private static int start(MachineSpec spec) { return spec.altar() ? 84 : 56; }

    public static int width(MachineSpec spec) {
        return Math.max(spec.altar() ? 192 : FactoryScrollLayout.DEFAULT_GUI_WIDTH,
                start(spec) + 38 + Math.min(7, spec.lanes()) * FactoryScrollLayout.PROCESS_STEP);
    }

    private static int columns(MachineSpec spec) {
        return FactoryScrollLayout.visibleProcesses(spec.lanes(), width(spec), start(spec),
                FactoryScrollLayout.PROCESS_STEP, FactoryScrollLayout.PROCESS_SLOT_WIDTH, 38);
    }

    public static int inputX(MachineSpec spec, int column) {
        int step = FactoryScrollLayout.PROCESS_STEP;
        return start(spec) + (width(spec) - start(spec) - 38 - columns(spec) * step) / 2 + column * step + 1;
    }

    public int firstLane() { return firstLane; }
    public int columns() { return columns(tile.spec()); }
    public int maxOffset() { return tile.spec().lanes() - columns(); }

    @Override protected Slot addSlot(Slot slot) {
        if (slot instanceof InventoryContainerSlot machine && !(slot instanceof IVirtualSlot)
                && (machine.getSlotType() == ContainerSlotType.INPUT || machine.getSlotType() == ContainerSlotType.OUTPUT)
                && maxOffset() > 0) {
            int lane = (slot.x - inputX(tile.spec(), 0)) / FactoryScrollLayout.PROCESS_STEP;
            return super.addSlot(new LaneSlot(machine, lane));
        }
        return super.addSlot(slot);
    }

    public final class LaneSlot extends InventoryContainerSlot {
        public final int lane;

        private LaneSlot(InventoryContainerSlot slot, int lane) {
            super((BasicInventorySlot) slot.getInventorySlot(), lane < columns() ? slot.x : -10_000, slot.y,
                    slot.getSlotType(), slot.getSlotOverlay(), slot::addWarnings, slot.getInventorySlot()::setStack);
            this.lane = lane;
        }

        @Override public boolean isActive() { return lane >= firstLane && lane < firstLane + columns(); }
        @Override public boolean mayPickup(Player player) { return isActive() && super.mayPickup(player); }
        @Override public boolean mayPlace(ItemStack stack) { return isActive() && super.mayPlace(stack); }
        @Override public ItemStack insertItem(ItemStack stack, Action action) {
            return isActive() ? super.insertItem(stack, action) : stack;
        }
    }

    @Override public void clicked(int index, int button, ClickType type, Player player) {
        if (index >= 0 && index < slots.size() && slots.get(index) instanceof LaneSlot lane && !lane.isActive()) return;
        super.clicked(index, button, type, player);
    }

    static int materialX(int index) { return 8 + index % 4 * 18; }
    static int materialY(int index) { return 18 + index / 4 * 18; }
    public int inventoryY() {
        return (tile.spec().altar() ? 116 : 98) + (maxOffset() > 0 ? FactoryScrollLayout.INVENTORY_Y_OFFSET : 0);
    }

    @Override protected int getInventoryXOffset() { return (width(tile.spec()) - 160) / 2; }
    @Override protected int getInventoryYOffset() { return inventoryY(); }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (!stillValid(player)) return false;
        if (button == SORT && tile.spec().lanes() > 1 && !player.level().isClientSide) {
            tile.toggleSorting();
            return true;
        }
        // Button zero dismantles the altar; offsets start at one.
        if (button > 0 && button <= maxOffset() + 1 && maxOffset() > 0) {
            firstLane = button - 1;
            return true;
        }
        if (button != 0 || !tile.spec().altar() || player.level().isClientSide) return false;
        tile.dismantle(player.getInventory());
        return true;
    }

    @Override public boolean stillValid(Player player) {
        return super.stillValid(player) && player.distanceToSqr(tile.getBlockPos().getCenter()) <= 64
                && ISecurityUtils.INSTANCE.canAccess(player, tile);
    }
}
