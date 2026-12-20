package dev.codeonigiri.mekanism_bm.client;

import dev.codeonigiri.mek_tier_lib.client.FactoryScrollAccess;
import dev.codeonigiri.mek_tier_lib.mixin.client.SlotPositionAccessor;
import mekanism.client.gui.element.GuiElement;
import mekanism.client.SpecialColors;
import mekanism.client.gui.element.GuiInsetElement;
import mekanism.common.MekanismLang;
import mekanism.common.util.text.BooleanStateDisplay.OnOff;
import mekanism.client.gui.element.slot.GuiSlot;
import net.minecraft.world.inventory.Slot;
import dev.codeonigiri.mekanism_bm.AltarLogic;
import dev.codeonigiri.mekanism_bm.MachineMenu;
import dev.codeonigiri.mekanism_bm.MachineTile;
import dev.codeonigiri.mekanism_bm.MekanizedBloodMagic;
import java.util.ArrayList;
import java.util.List;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.client.gui.GuiConfigurableTile;
import mekanism.client.gui.element.bar.GuiVerticalPowerBar;
import mekanism.client.gui.element.button.MekanismButton;
import mekanism.client.gui.element.gauge.GaugeType;
import mekanism.client.gui.element.gauge.GuiFluidGauge;
import mekanism.client.gui.element.progress.GuiProgress;
import mekanism.client.gui.element.progress.ProgressType;
import mekanism.client.gui.element.tab.GuiEnergyTab;
import mekanism.client.render.MekanismRenderer;
import mekanism.common.util.MekanismUtils;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = MekanizedBloodMagic.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MachineClient {
    @SubscribeEvent public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(MekanizedBloodMagic.MENU.get(), MachineScreen::new));
    }

    private static final class MachineScreen extends GuiConfigurableTile<MachineTile, MachineMenu> implements FactoryScrollAccess {
        private boolean dragging;
        MachineScreen(MachineMenu menu, Inventory inventory, Component title) {
            super(menu, inventory, title);
            imageWidth = MachineMenu.width(tile.spec());
            imageHeight = menu.inventoryY() + 82;
            inventoryLabelX = (imageWidth - 160) / 2;
            inventoryLabelY = menu.inventoryY() - 12;
            titleLabelY = 4;
            dynamicSlots = true;
        }

        @Override protected void addGuiElements() {
            super.addGuiElements();
            var spec = tile.spec();
            fluid(tile.essence(), imageWidth - 35);
            // GuiSortingTab itself accepts only Mekanism's TileEntityFactory.
            if (spec.lanes() > 1) addElement(new GuiInsetElement<MachineTile>(
                    MekanismUtils.getResource(MekanismUtils.ResourceType.GUI, "sorting.png"), this, tile, -26, 62, 35, 18, true) {
                @Override protected void colorTab(GuiGraphics g) { MekanismRenderer.color(g, SpecialColors.TAB_FACTORY_SORT); }
                @Override public void drawBackground(GuiGraphics g, int x, int y, float tick) {
                    super.drawBackground(g, x, y, tick);
                    drawTextScaledBound(g, OnOff.of(tile.isSorting()).getTextComponent(), relativeX + 3, relativeY + 24, titleTextColor(), 21);
                }
                @Override public void renderToolTip(GuiGraphics g, int x, int y) {
                    displayTooltips(g, x, y, MekanismLang.AUTO_SORT.translate());
                }
                @Override public void onClick(double x, double y, int button) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MachineMenu.SORT);
                }
            });
            if (spec.processor()) fluid(tile.feed(), 7);
            else addElement(new MekanismButton(this, 84, inventoryLabelY - 22, 68, 14,
                    Component.translatable("gui.mekanism_bm.dismantle"), () -> {
                        if (hasShiftDown()) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, 0);
                    }, (button, graphics, x, y) -> button.displayTooltips(graphics, x, y,
                            Component.translatable("gui.mekanism_bm.dismantle_hint"))));
            addElement(new GuiVerticalPowerBar(this, tile.energy(), imageWidth - 12, 16, 66));
            addElement(new GuiEnergyTab(this, this::details));
            for (int i = 0; i < menu.columns(); i++) {
                int column = i;
                addElement(new GuiProgress(() -> {
                    int lane = menu.firstLane() + column;
                    return (double) tile.progress(lane) / Math.max(1, tile.duration(lane));
                }, ProgressType.DOWN, this, MachineMenu.inputX(spec, column) + 4, 37) {
                    @Override public void renderToolTip(GuiGraphics graphics, int mx, int my) {
                        int lane = menu.firstLane() + column;
                        var label = Component.translatable("gui.mekanism_bm.lane", lane + 1,
                                Component.translatable("gui.mekanism_bm.status." + tile.status(lane)));
                        var recipe = spec.altar() ? AltarLogic.recipe(tile.getLevel(), tile.input(lane).getStack()) : null;
                        if (recipe == null) displayTooltips(graphics, mx, my, label);
                        else displayTooltips(graphics, mx, my, label, recipe.getOutput().getHoverName());
                    }
                });
            }
        }

        @Override public boolean mekTierLib$hasProcessScroll() { return menu.maxOffset() > 0; }
        @Override public boolean mekTierLib$isProcessSlot(Slot slot) { return slot instanceof MachineMenu.LaneSlot; }
        @Override public boolean mekTierLib$isProcessSlotVisible(Slot slot) { return slot.isActive(); }
        @Override public boolean mekTierLib$isProcessWidget(GuiElement widget) {
            return !widget.isOverlay && (widget instanceof GuiSlot || widget instanceof GuiProgress)
                    && widget.getRelativeX() >= mekTierLib$getTrackLeft() && widget.getRelativeY() < 80;
        }
        @Override public int mekTierLib$getGuiLeft() { return leftPos; }
        @Override public int mekTierLib$getGuiTop() { return topPos; }
        @Override public int mekTierLib$getTrackLeft() { return MachineMenu.inputX(tile.spec(), 0) - 1; }
        @Override public int mekTierLib$getTrackRight() { return MachineMenu.inputX(tile.spec(), menu.columns() - 1) + 17; }
        @Override public int mekTierLib$getTrackY() { return 83; }
        private int trackWidth() { return mekTierLib$getTrackRight() - mekTierLib$getTrackLeft(); }
        @Override public int mekTierLib$getThumbWidth() { return trackWidth() * menu.columns() / tile.spec().lanes(); }
        private int travel() { return trackWidth() - mekTierLib$getThumbWidth(); }
        @Override public int mekTierLib$getThumbLeft() {
            return mekTierLib$getTrackLeft() + Math.round((float) travel() * menu.firstLane() / menu.maxOffset());
        }
        @Override public boolean mekTierLib$isProcessArea(double x, double y) {
            return mekTierLib$hasProcessScroll() && getWindowHovering(x, y) == null
                    && x >= leftPos + mekTierLib$getTrackLeft() && x < leftPos + mekTierLib$getTrackRight()
                    && y >= topPos + 10 && y <= topPos + mekTierLib$getTrackY() + 5;
        }
        @Override public boolean mekTierLib$isScrollTrack(double x, double y) {
            return mekTierLib$isProcessArea(x, y) && y >= topPos + mekTierLib$getTrackY() - 2;
        }
        @Override public void mekTierLib$startScrollDrag() { dragging = true; }
        @Override public boolean mekTierLib$isScrollDragging() { return dragging; }
        @Override public void mekTierLib$stopScrollDrag() { dragging = false; }
        @Override public void mekTierLib$scrollTo(double x) {
            double local = x - leftPos - mekTierLib$getTrackLeft() - mekTierLib$getThumbWidth() / 2.0;
            mekTierLib$scrollBy((int) Math.round(local * menu.maxOffset() / travel()) - menu.firstLane());
        }
        @Override public void mekTierLib$scrollBy(int amount) {
            int target = Math.max(0, Math.min(menu.maxOffset(), menu.firstLane() + amount));
            if (target == menu.firstLane() || !menu.clickMenuButton(minecraft.player, target + 1)) return;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, target + 1);
            for (var slot : menu.getInventoryContainerSlots()) {
                if (slot instanceof MachineMenu.LaneSlot lane) {
                    ((SlotPositionAccessor) slot).mekTierLib$setX(lane.isActive()
                            ? MachineMenu.inputX(tile.spec(), lane.lane - target) : -10_000);
                }
            }
        }

        private void fluid(IExtendedFluidTank tank, int x) {
            addElement(new GuiFluidGauge(() -> tank, () -> tile.getFluidTanks(null), GaugeType.STANDARD, this, x, 16));
        }

        private List<Component> details() {
            var lines = new ArrayList<Component>();
            lines.add(MekanismUtils.getEnergyDisplayShort(tile.energy().getEnergy()));
            if (tile.spec().altar()) {
                lines.add(Component.translatable("gui.mekanism_bm.altar_tier", tile.altarTier()));
                for (int i = 0; i < 6; i++) lines.add(Component.translatable("gui.mekanism_bm.rune_" + i, tile.runeInfo()[i]));
                if (tile.altarTier() == 0) lines.add(Component.translatable("gui.mekanism_bm.structure"));
                else AltarLogic.inspect(tile).missing().forEach((type, count) -> lines.add(Component.translatable(
                        "gui.mekanism_bm.missing", Component.translatable("gui.mekanism_bm." + type.name()), count)));
            }
            return lines;
        }

        @Override protected void drawForegroundText(GuiGraphics graphics, int mouseX, int mouseY) {
            renderTitleText(graphics);
            graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, titleTextColor(), false);
            if (tile.spec().altar()) {
                graphics.drawString(font, Component.translatable("gui.mekanism_bm.altar_tier", tile.altarTier()),
                        8, 92, titleTextColor(), false);
            }
        }
    }
}
