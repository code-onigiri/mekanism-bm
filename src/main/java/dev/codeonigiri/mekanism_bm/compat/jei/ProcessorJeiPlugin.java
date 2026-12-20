package dev.codeonigiri.mekanism_bm.compat.jei;

import dev.codeonigiri.mekanism_bm.MekanizedBloodMagic;
import dev.codeonigiri.mekanism_bm.ProcessorLogic;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;
import wayoftime.bloodmagic.common.fluid.BloodMagicFluids;
import wayoftime.bloodmagic.common.item.BloodMagicItems;
import wayoftime.bloodmagic.compat.jei.altar.BloodAltarRecipeCategory;

@JeiPlugin
public final class ProcessorJeiPlugin implements IModPlugin {
    public static final RecipeType<Processing> TYPE = RecipeType.create(MekanizedBloodMagic.MOD_ID, "processing", Processing.class);
    private static final ResourceLocation UID = new ResourceLocation(MekanizedBloodMagic.MOD_ID, "jei");

    @Override public ResourceLocation getPluginUid() { return UID; }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new ProcessingCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        MekanizedBloodMagic.MACHINES.forEach((id, block) -> {
            if (block.get().spec().processor()) registration.addRecipeCatalysts(TYPE, block.get());
            if (block.get().spec().altar()) registration.addRecipeCatalysts(BloodAltarRecipeCategory.RECIPE_TYPE, block.get());
        });
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        List<Processing> recipes = new ArrayList<>();
        for (var item : ForgeRegistries.ITEMS) {
            var input = item.getDefaultInstance();
            if (!input.isEmpty()) addRecipes(recipes, input, FluidStack.EMPTY);
        }
        for (var fluid : ForgeRegistries.FLUIDS) {
            if (fluid.defaultFluidState().isSource()) addRecipes(recipes, ItemStack.EMPTY, new FluidStack(fluid, 100));
        }
        registration.addRecipes(TYPE, recipes);
        MekanizedBloodMagic.MACHINES.values().forEach(block -> registration.addIngredientInfo(
                block.get().asItem(), Component.translatable("jei.mekanism_bm.machine." + (block.get().spec().altar() ? "altar" : "processor"))));
    }

    private static void addRecipes(List<Processing> recipes, ItemStack input, FluidStack fluid) {
        int previous = 0;
        for (int tier = 1; tier <= 4; tier++) {
            int amount = input.isEmpty() ? ProcessorLogic.fluidYield(fluid, tier) : ProcessorLogic.yieldFor(input, tier);
            if (amount > 0 && amount != previous) recipes.add(new Processing(input, fluid, amount, tier));
            previous = amount;
        }
    }

    public record Processing(ItemStack item, FluidStack fluid, int output, int tier) {}

    private static final class ProcessingCategory implements IRecipeCategory<Processing> {
        private final mezz.jei.api.gui.drawable.IDrawable icon;

        ProcessingCategory(IGuiHelper helper) {
            icon = helper.createDrawableItemStack(MekanizedBloodMagic.MACHINES.get("blood_processor_normal").get().asItem().getDefaultInstance());
        }

        @Override public RecipeType<Processing> getRecipeType() { return TYPE; }
        @Override public Component getTitle() { return Component.translatable("block.mekanism_bm.blood_processor_normal"); }
        @Override public int getWidth() { return 110; }
        @Override public int getHeight() { return 48; }
        @Override public mezz.jei.api.gui.drawable.IDrawable getIcon() { return icon; }
        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Processing recipe, mezz.jei.api.recipe.IFocusGroup focuses) {
            if (!recipe.item().isEmpty()) builder.addSlot(mezz.jei.api.recipe.RecipeIngredientRole.INPUT, 4, 15).addItemStack(recipe.item());
            else builder.addSlot(mezz.jei.api.recipe.RecipeIngredientRole.INPUT, 4, 15).addFluidStack(recipe.fluid().getFluid(), recipe.fluid().getAmount());
            builder.addSlot(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, 70, 15)
                    .addFluidStack(BloodMagicFluids.LIFE_ESSENCE_FLUID.get(), recipe.output());
            builder.addSlot(mezz.jei.api.recipe.RecipeIngredientRole.CATALYST, 37, 15)
                    .addItemStack(new ItemStack(switch (recipe.tier()) {
                        case 1 -> BloodMagicItems.WEAK_BLOOD_ORB.get();
                        case 2 -> BloodMagicItems.APPRENTICE_BLOOD_ORB.get();
                        case 3 -> BloodMagicItems.MAGICIAN_BLOOD_ORB.get();
                        default -> BloodMagicItems.MASTER_BLOOD_ORB.get();
                    }));
        }

        @Override
        public void draw(Processing recipe, mezz.jei.api.gui.ingredient.IRecipeSlotsView slots,
                net.minecraft.client.gui.GuiGraphics graphics, double mouseX, double mouseY) {
            graphics.drawString(net.minecraft.client.Minecraft.getInstance().font,
                    Component.translatableWithFallback("jei.mekanism_bm.orb_tier", "Orb tier %s", recipe.tier()),
                    29, 34, 0x404040, false);
        }
    }
}
