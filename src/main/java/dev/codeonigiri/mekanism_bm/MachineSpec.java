package dev.codeonigiri.mekanism_bm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

public record MachineSpec(String kind, String tier, int lanes, int capacity) {
    private record Tier(String name, String mod, int lanes, String... previous) {}

    private static final List<Tier> TIERS = List.of(
            new Tier("normal", "mekanism", 1),
            new Tier("basic", "mekanism", 3, "normal"),
            new Tier("advanced", "mekanism", 5, "basic"),
            new Tier("elite", "mekanism", 7, "advanced"),
            new Tier("ultimate", "mekanism", 9, "elite"),
            new Tier("absolute", "mekanism_extras", 11, "ultimate"),
            new Tier("supreme", "mekanism_extras", 13, "absolute"),
            new Tier("cosmic", "mekanism_extras", 15, "supreme"),
            new Tier("infinite", "mekanism_extras", 17, "cosmic"),
            new Tier("overclocked", "evolvedmekanism", 11, "ultimate"),
            new Tier("quantum", "evolvedmekanism", 13, "overclocked"),
            new Tier("dense", "evolvedmekanism", 15, "quantum"),
            new Tier("multiversal", "evolvedmekanism", 17, "dense"),
            new Tier("absolute_overclocked", "emextras", 12, "absolute", "overclocked"),
            new Tier("supreme_quantum", "emextras", 14, "supreme", "quantum", "absolute_overclocked"),
            new Tier("cosmic_dense", "emextras", 16, "cosmic", "dense", "supreme_quantum"),
            new Tier("infinite_multiversal", "emextras", 18, "infinite", "multiversal", "cosmic_dense"),
            new Tier("creative", "evolvedmekanism", 19));

    static List<MachineSpec> enabled() {
        var specs = new ArrayList<MachineSpec>();
        for (var t : TIERS) {
            if (!ModList.get().isLoaded(t.mod)) continue;
            for (String kind : List.of("blood_processor", "blood_altar_factory")) {
                specs.add(new MachineSpec(kind, t.name, t.lanes, 64_000 * t.lanes));
            }
        }
        return specs;
    }

    MachineBlock upgrade(ResourceLocation item) {
        if (!item.getPath().endsWith("_tier_installer")) return null;
        for (var t : TIERS) {
            if (item.getNamespace().equals(t.mod) && item.getPath().equals(t.name + "_tier_installer")) {
                for (String from : t.previous) {
                    if (tier.equals(from)) {
                        var target = MekanizedBloodMagic.MACHINES.get(kind + "_" + t.name);
                        return target == null ? null : target.get();
                    }
                }
            }
        }
        return null;
    }

    public String id() { return kind + "_" + tier; }
    public boolean processor() { return kind.equals("blood_processor"); }
    public boolean altar() { return kind.equals("blood_altar_factory"); }
}
