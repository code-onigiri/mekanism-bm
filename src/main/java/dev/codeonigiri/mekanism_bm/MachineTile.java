package dev.codeonigiri.mekanism_bm;

import java.util.ArrayList;
import java.util.List;
import mekanism.api.AutomationType;
import mekanism.api.IContentsListener;
import mekanism.api.RelativeSide;
import mekanism.api.fluid.IExtendedFluidTank;
import mekanism.api.inventory.IInventorySlot;
import mekanism.api.providers.IBlockProvider;
import mekanism.common.capabilities.energy.MachineEnergyContainer;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.capabilities.holder.energy.EnergyContainerHelper;
import mekanism.common.capabilities.holder.energy.IEnergyContainerHolder;
import mekanism.common.capabilities.holder.fluid.FluidTankHelper;
import mekanism.common.capabilities.holder.fluid.IFluidTankHolder;
import mekanism.common.capabilities.holder.slot.IInventorySlotHolder;
import mekanism.common.capabilities.holder.slot.InventorySlotHelper;
import mekanism.common.inventory.container.MekanismContainer;
import mekanism.common.inventory.container.sync.SyncableBoolean;
import mekanism.api.NBTConstants;
import mekanism.common.inventory.container.slot.ContainerSlotType;
import mekanism.common.inventory.slot.BasicInventorySlot;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.tile.component.TileComponentConfig;
import mekanism.common.tile.component.TileComponentEjector;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.prefab.TileEntityConfigurableMachine;
import mekanism.common.util.MekanismUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;

public final class MachineTile extends TileEntityConfigurableMachine {
    // Mekanism invokes the holder hooks from super(), before subclass initializers run.
    private List<IInventorySlot> materials, inputs, outputs;
    private IExtendedFluidTank essence, feed;
    private MachineEnergyContainer<MachineTile> energy;
    private final MachineWork work;

    MachineTile(IBlockProvider provider, BlockPos pos, BlockState state) {
        super(provider, pos, state);
        work = new MachineWork(this);
        configComponent = new TileComponentConfig(this, TransmissionType.ITEM, TransmissionType.FLUID, TransmissionType.ENERGY);
        setupPorts();
    }

    public MachineSpec spec() { return ((MachineBlock) getBlockType()).spec(); }
    @Override public net.minecraft.network.chat.Component getDisplayName() { return getName(); }

    void dismantle(net.minecraft.world.entity.player.Inventory inventory) {
        for (var slot : getInventorySlots(null)) {
            if (slot.isEmpty()) continue;
            var stack = slot.getStack();
            slot.setEmpty();
            inventory.placeItemBackInInventory(stack, false);
        }
        // No fluid is debited until completion. Clearing the jobs releases it in the shared tank.
        work.reset();
        setChanged();
    }
    public IExtendedFluidTank essence() { return essence; }
    public IExtendedFluidTank feed() { return feed; }
    public MachineEnergyContainer<MachineTile> energy() { return energy; }
    public IInventorySlot input(int lane) { return inputs.get(lane); }
    public IInventorySlot output(int lane) { return outputs.get(lane); }
    public IInventorySlot material(int index) { return materials.get(index); }
    public IInventorySlot catalyst() { return materials.get(0); }
    public int progress(int lane) { return work.progress(lane); }
    public int duration(int lane) { return work.duration(lane); }
    public int status(int lane) { return work.status(lane); }
    public int altarTier() { return work.altarTier(); }
    public int[] runeInfo() { return work.runeInfo(); }

    private boolean sorting, sortNeeded;
    public boolean isSorting() { return sorting; }
    void requestSort() { sortNeeded = true; }

    void toggleSorting() {
        sorting = !sorting;
        sortNeeded = sorting;
        setChanged();
    }

    @Override protected IInventorySlotHolder getInitialInventory(IContentsListener listener) {
        var spec = spec();
        materials = new ArrayList<>();
        inputs = new ArrayList<>();
        outputs = new ArrayList<>();
        var helper = InventorySlotHelper.forSideWithConfig(this::getDirection, () -> configComponent);
        if (spec.altar()) {
            IContentsListener materialListener = () -> {
                work.invalidateSetup();
                listener.onContentsChanged();
            };
            for (int i = 0; i < 16; i++) {
                var slot = BasicInventorySlot.at(AltarLogic::validMaterial, materialListener,
                        MachineMenu.materialX(i), MachineMenu.materialY(i));
                slot.setSlotType(ContainerSlotType.EXTRA);
                materials.add(helper.addSlot(slot));
            }
        } else {
            var catalyst = BasicInventorySlot.at(stack -> ProcessorLogic.orbTier(stack) > 0, listener, 34, 63);
            catalyst.setSlotType(ContainerSlotType.EXTRA);
            materials.add(helper.addSlot(catalyst));
        }
        IContentsListener laneListener = spec.lanes() == 1 ? listener : () -> {
            requestSort();
            listener.onContentsChanged();
        };
        // Stable prefix: a higher tier only appends new lane pairs to the serialized inventory.
        for (int i = 0; i < spec.lanes(); i++) {
            int x = MachineMenu.inputX(spec, i), y = 18;
            var input = BasicInventorySlot.at(BasicInventorySlot.notExternal, (stack, automation) -> spec.processor()
                    ? ProcessorLogic.yieldFor(stack, 4) > 0 : AltarLogic.recipe(getLevel(), stack) != null, laneListener, x, y);
            input.setSlotType(ContainerSlotType.INPUT);
            inputs.add(helper.addSlot(input));
            if (spec.altar()) outputs.add(helper.addSlot(OutputInventorySlot.at(laneListener, x, y + 42)));
        }
        return helper.build();
    }

    @Override protected IFluidTankHolder getInitialFluidTanks(IContentsListener listener) {
        var helper = FluidTankHelper.forSideWithConfig(this::getDirection, () -> configComponent);
        var spec = spec();
        if (spec.processor()) {
            essence = helper.addTank(BasicFluidTank.create(spec.capacity(), BasicFluidTank.alwaysTrueBi,
                    BasicFluidTank.internalOnly, MachineTile::isEssence, listener));
            feed = helper.addTank(BasicFluidTank.input(100_000, ProcessorLogic::accepts, listener));
        } else {
            essence = helper.addTank(new BasicFluidTank(spec.capacity(), BasicFluidTank.alwaysTrue,
                    BasicFluidTank.alwaysTrue, MachineTile::isEssence, listener) {
                @Override public int getCapacity() {
                    return Math.max(getFluidAmount(), spec.capacity() + 2_000 * (work == null ? 0 : runeInfo()[1]));
                }
                @Override protected int getRate(AutomationType type) {
                    return type == AutomationType.EXTERNAL ? 1_000 * (1 + runeInfo()[2]) : Integer.MAX_VALUE;
                }
            });
        }
        return helper.build();
    }

    private boolean enabled() { return MekanismUtils.canFunction(this); }

    private static boolean isEssence(FluidStack stack) {
        return stack.getFluid() == BloodMagicFluids.LIFE_ESSENCE_FLUID.get();
    }

    @Override protected IEnergyContainerHolder getInitialEnergyContainers(IContentsListener listener) {
        var helper = EnergyContainerHelper.forSideWithConfig(this::getDirection, () -> configComponent);
        energy = helper.addContainer(MachineEnergyContainer.input(this, listener));
        return helper.build();
    }

    private void setupPorts() {
        configComponent.setupInputConfig(TransmissionType.ENERGY, energy);
        var items = configComponent.getConfig(TransmissionType.ITEM);
        items.addSlotInfo(DataType.INPUT, new InventorySlotInfo(true, false, inputs));
        items.addSlotInfo(DataType.EXTRA, new InventorySlotInfo(true, false, materials));
        items.fill(DataType.INPUT);
        items.setDataType(DataType.EXTRA, RelativeSide.BACK);
        if (spec().altar()) {
            items.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, outputs));
            var both = new ArrayList<>(inputs);
            both.addAll(outputs);
            items.addSlotInfo(DataType.INPUT_OUTPUT, new InventorySlotInfo(true, true, both));
            items.setDataType(DataType.OUTPUT, RelativeSide.RIGHT);
        } else items.setCanEject(false);
        var fluid = configComponent.getConfig(TransmissionType.FLUID);
        if (spec().processor()) {
            configComponent.setupIOConfig(TransmissionType.FLUID, feed, essence, RelativeSide.RIGHT);
            fluid.setEjecting(true);
        } else {
            fluid.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, essence));
            fluid.addSlotInfo(DataType.OUTPUT, new FluidSlotInfo(false, true, essence));
            fluid.addSlotInfo(DataType.INPUT_OUTPUT, new FluidSlotInfo(true, true, essence));
            fluid.fill(DataType.INPUT);
        }
        ejectorComponent = new TileComponentEjector(this).setCanEject(type -> enabled());
        ejectorComponent.setOutputData(configComponent, TransmissionType.FLUID);
        if (spec().altar()) ejectorComponent.setOutputData(configComponent, TransmissionType.ITEM);
    }

    @Override protected void onUpdateServer() {
        super.onUpdateServer();
        if (sorting && (sortNeeded || mekanism.common.CommonWorldTickHandler.flushTagAndRecipeCaches)) {
            work.sortInventory();
            sortNeeded = false;
        }
        setActive(enabled() && work.tick());
    }

    @Override public void addContainerTrackers(MekanismContainer container) {
        super.addContainerTrackers(container);
        work.track(container);
        if (spec().lanes() > 1) container.track(SyncableBoolean.create(this::isSorting, value -> sorting = value));
    }

    @Override public void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        work.save(tag);
        if (sorting) tag.putBoolean(NBTConstants.SORTING, true);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        work.load(tag);
        sorting = spec().lanes() > 1 && tag.getBoolean(NBTConstants.SORTING);
        sortNeeded = sorting;
    }

    boolean copyStateTo(MachineTile target) {
        if (!spec().kind().equals(target.spec().kind()) || target.spec().capacity() < spec().capacity()) return false;
        target.load(saveWithoutMetadata());
        return true;
    }
}
