package dev.codeonigiri.mekanism_bm;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import wayoftime.bloodmagic.altar.AltarTier;
import wayoftime.bloodmagic.altar.ComponentType;
import wayoftime.bloodmagic.common.block.BloodMagicBlocks;
import wayoftime.bloodmagic.impl.BloodMagicAPI;
import wayoftime.bloodmagic.recipe.RecipeBloodAltar;

public final class AltarLogic {
    private static final Map<AltarTier, Map<ComponentType, Integer>> REQUIREMENTS = new EnumMap<>(AltarTier.class);
    static {
        for (var tier : AltarTier.values()) {
            var counts = new EnumMap<ComponentType, Integer>(ComponentType.class);
            for (var part : tier.getAltarComponents()) counts.merge(part.getComponent(), 1, Integer::sum);
            REQUIREMENTS.put(tier, counts);
        }
    }

    public record Setup(int tier, int speed, int capacity, int displacement, int charging, int sacrifice,
                        int selfSacrifice, Map<ComponentType, Integer> missing) {}

    private AltarLogic() {}

    public static Setup inspect(MachineTile tile) {
        int altars = 0, speed = 0, capacity = 0, displacement = 0, charging = 0, sacrifice = 0, selfSacrifice = 0;
        var supplied = new EnumMap<ComponentType, Integer>(ComponentType.class);
        for (int i = 0; i < 16; i++) {
            ItemStack stack = tile.material(i).getStack();
            if (stack.isEmpty()) continue;
            if (stack.is(BloodMagicBlocks.BLOOD_ALTAR.get().asItem())) {
                altars += stack.getCount();
                continue;
            }
            var type = component(stack);
            supplied.merge(type, stack.getCount(), Integer::sum);
            if (type != ComponentType.BLOODRUNE) continue;
            String id = stack.getItem().builtInRegistryHolder().key().location().getPath();
            int count = stack.getCount() * (id.endsWith("2") ? 2 : 1);
            if (id.startsWith("speedrune") || id.startsWith("accelerationrune")) speed += count;
            else if (id.startsWith("altarcapacityrune")) capacity += count;
            else if (id.startsWith("bettercapacityrune")) capacity += count * 2;
            else if (id.startsWith("dislocationrune")) displacement += count;
            else if (id.startsWith("chargingrune")) charging += count;
            else if (id.startsWith("sacrificerune")) sacrifice += count;
            else if (id.startsWith("selfsacrificerune")) selfSacrifice += count;
        }
        if (altars != 1 || supplied.getOrDefault(ComponentType.BLOODRUNE, 0) > REQUIREMENTS.get(AltarTier.SIX).get(ComponentType.BLOODRUNE)) {
            return new Setup(0, 0, 0, 0, 0, 0, 0, Map.of());
        }
        int tier = 0;
        var missing = new EnumMap<ComponentType, Integer>(ComponentType.class);
        for (var candidate : AltarTier.values()) {
            for (var need : REQUIREMENTS.get(candidate).entrySet()) {
                int deficit = need.getValue() - supplied.getOrDefault(need.getKey(), 0);
                if (deficit > 0) missing.put(need.getKey(), deficit);
            }
            if (!missing.isEmpty()) break;
            tier = candidate.toInt();
        }
        return new Setup(tier, speed, capacity, displacement, charging, sacrifice, selfSacrifice, missing);
    }

    private static ComponentType component(ItemStack stack) {
        for (var type : ComponentType.values()) {
            if (type == ComponentType.NOTAIR) continue;
            for (var state : BloodMagicAPI.INSTANCE.getComponentStates(type)) {
                if (stack.is(state.getBlock().asItem())) return type;
            }
        }
        // Blood Magic uses generic non-air pillars; never count a cap or rune twice.
        return ComponentType.NOTAIR;
    }

    public static RecipeBloodAltar recipe(Level level, ItemStack input) {
        return level == null ? null : BloodMagicAPI.INSTANCE.getRecipeRegistrar().getBloodAltar(level, input);
    }

    static boolean validMaterial(ItemStack stack) { return stack.getItem() instanceof BlockItem; }
}
