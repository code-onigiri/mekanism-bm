package dev.codeonigiri.mekanism_bm;

import java.util.LinkedHashMap;
import java.util.Map;
import mekanism.common.recipe.serializer.WrappedShapedRecipeSerializer;
import mekanism.common.registration.impl.BlockRegistryObject;
import mekanism.common.registration.impl.ContainerTypeDeferredRegister;
import mekanism.common.registration.impl.ContainerTypeRegistryObject;
import mekanism.common.registration.impl.TileEntityTypeDeferredRegister;
import mekanism.common.registration.impl.TileEntityTypeRegistryObject;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(MekanizedBloodMagic.MOD_ID)
public final class MekanizedBloodMagic {
    public static final String MOD_ID = "mekanism_bm";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD_ID);
    private static final TileEntityTypeDeferredRegister TILES = new TileEntityTypeDeferredRegister(MOD_ID);
    private static final ContainerTypeDeferredRegister MENUS = new ContainerTypeDeferredRegister(MOD_ID);
    public static final ContainerTypeRegistryObject<MachineMenu> MENU =
            MENUS.register("machine", MachineTile.class, MachineMenu::new);
    public static final Map<String, RegistryObject<MachineBlock>> MACHINES = new LinkedHashMap<>();
    private static final Map<String, TileEntityTypeRegistryObject<MachineTile>> TYPES = new LinkedHashMap<>();
    static final WrappedShapedRecipeSerializer<UpgradeRecipe> UPGRADE = new WrappedShapedRecipeSerializer<>(UpgradeRecipe::new);

    public MekanizedBloodMagic(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        for (var spec : MachineSpec.enabled()) {
            var block = BLOCKS.register(spec.id(), () -> new MachineBlock(spec, TYPES.get(spec.id())));
            var item = ITEMS.register(spec.id(), () -> new BlockItem(block.get(), new Item.Properties()));
            MACHINES.put(spec.id(), block);
            var provider = new BlockRegistryObject<>(block, item);
            TYPES.put(spec.id(), TILES.register(provider, (pos, state) -> new MachineTile(provider, pos, state)));
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
        MENUS.register(bus);
        var serializers = DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, MOD_ID);
        serializers.register("upgrade", () -> UPGRADE);
        serializers.register(bus);
        var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);
        tabs.register("machines", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup." + MOD_ID))
                .icon(() -> MACHINES.get("blood_processor_normal").get().asItem().getDefaultInstance())
                .displayItems((params, output) -> MACHINES.values().forEach(block -> output.accept(block.get())))
                .build());
        tabs.register(bus);
    }
}
