package dev.codeonigiri.mekanism_bm;

import mekanism.common.recipe.WrappedShapedRecipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;

final class UpgradeRecipe extends WrappedShapedRecipe {
    UpgradeRecipe(ShapedRecipe recipe) {
        super(recipe);
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess access) {
        ItemStack result = getInternal().assemble(grid, access);
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack input = grid.getItem(i);
            if (input.getItem() instanceof BlockItem item && item.getBlock() instanceof MachineBlock) {
                var data = input.getTagElement(MachineBlock.DATA);
                if (data != null) result.addTagElement(MachineBlock.DATA, data.copy());
                if (input.hasCustomHoverName()) result.setHoverName(input.getHoverName());
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return MekanizedBloodMagic.UPGRADE;
    }
}
