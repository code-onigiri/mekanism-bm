package dev.codeonigiri.mekanism_bm;

import java.util.EnumSet;
import java.util.List;
import mekanism.api.Upgrade;
import mekanism.api.math.FloatingLong;
import mekanism.api.security.ISecurityUtils;
import mekanism.common.MekanismLang;
import mekanism.common.block.attribute.AttributeEnergy;
import mekanism.common.block.attribute.AttributeGui;
import mekanism.common.block.attribute.AttributeStateFacing;
import mekanism.common.block.attribute.AttributeUpgradeSupport;
import mekanism.common.block.attribute.Attributes;
import mekanism.common.block.prefab.BlockTile;
import mekanism.common.content.blocktype.BlockTypeTile;
import mekanism.common.registration.impl.TileEntityTypeRegistryObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;

public final class MachineBlock extends BlockTile<MachineTile, BlockTypeTile<MachineTile>> {
    static final String DATA = "MachineData";
    private static final ResourceLocation SELF = ResourceLocation.fromNamespaceAndPath(MekanizedBloodMagic.MOD_ID, "machine");
    private final MachineSpec spec;

    MachineBlock(MachineSpec spec, TileEntityTypeRegistryObject<MachineTile> tile) {
        super(type(spec, tile), properties(spec));
        this.spec = spec;
    }

    private static Properties properties(MachineSpec spec) {
        var properties = Properties.of().strength(3.5F).requiresCorrectToolForDrops();
        if (!spec.id().equals("blood_processor_normal")) {
            properties.lootFrom(() -> MekanizedBloodMagic.MACHINES.get("blood_processor_normal").get());
        }
        return properties;
    }

    private static BlockTypeTile<MachineTile> type(MachineSpec spec, TileEntityTypeRegistryObject<MachineTile> tile) {
        var type = new BlockTypeTile<>(() -> tile, MekanismLang.DESCRIPTION_FACTORY);
        type.add(new AttributeGui(() -> MekanizedBloodMagic.MENU, null), new AttributeStateFacing(),
                Attributes.ACTIVE, Attributes.REDSTONE, Attributes.SECURITY);
        type.add(Attributes.INVENTORY, new AttributeUpgradeSupport(EnumSet.of(Upgrade.SPEED, Upgrade.ENERGY)),
                new AttributeEnergy(() -> FloatingLong.createConst(100),
                        () -> FloatingLong.createConst(200_000L * spec.lanes())));
        return type;
    }

    public MachineSpec spec() { return spec; }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var stack = player.getItemInHand(hand);
        var next = spec.upgrade(BuiltInRegistries.ITEM.getKey(stack.getItem()));
        if (next == null) return super.use(state, level, pos, player, hand, hit);
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!player.mayBuild() || !level.mayInteract(player, pos) || !(level.getBlockEntity(pos) instanceof MachineTile tile)
                || !ISecurityUtils.INSTANCE.canAccessOrDisplayError(player, tile) || !tile.playersUsing.isEmpty()) {
            return InteractionResult.FAIL;
        }
        BlockState upgraded = next.withPropertiesOf(state);
        var replacement = next.newBlockEntity(pos, upgraded);
        if (replacement == null || !tile.copyStateTo(replacement)) return InteractionResult.FAIL;
        if (!level.setBlock(pos, upgraded, Block.UPDATE_CLIENTS)) return InteractionResult.FAIL;
        level.setBlockEntity(replacement);
        replacement.updatePower();
        replacement.setChanged();
        level.updateNeighborsAt(pos, next);
        if (!player.getAbilities().instabuild) stack.shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        var entity = builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        builder.withDynamicDrop(SELF, output -> {
            var drop = new ItemStack(this);
            if (entity instanceof MachineTile tile) {
                drop.addTagElement(DATA, tile.saveWithoutMetadata());
                if (tile.hasCustomName()) drop.setHoverName(tile.getCustomName());
            }
            output.accept(drop);
        });
        return super.getDrops(state, builder);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        var data = stack.getTagElement(DATA);
        if (!level.isClientSide && data != null && level.getBlockEntity(pos) instanceof MachineTile tile) {
            tile.load(data);
            tile.updatePower();
            tile.setChanged();
            tile.sendUpdatePacket();
        }
    }
}
