package br.biomecompass.client;

import java.util.Map;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Um item representativo para cada bioma. */
final class Icons {
	private static final Map<String, String> EXACT = Map.ofEntries(
			Map.entry("plains", "short_grass"), Map.entry("sunflower_plains", "sunflower"),
			Map.entry("snowy_plains", "snow_block"), Map.entry("ice_spikes", "packed_ice"),
			Map.entry("desert", "cactus"), Map.entry("swamp", "lily_pad"),
			Map.entry("mangrove_swamp", "mangrove_propagule"), Map.entry("forest", "oak_sapling"),
			Map.entry("flower_forest", "poppy"), Map.entry("birch_forest", "birch_sapling"),
			Map.entry("old_growth_birch_forest", "birch_log"), Map.entry("dark_forest", "dark_oak_sapling"),
			Map.entry("pale_garden", "pale_oak_sapling"), Map.entry("taiga", "spruce_sapling"),
			Map.entry("snowy_taiga", "sweet_berries"), Map.entry("old_growth_pine_taiga", "podzol"),
			Map.entry("old_growth_spruce_taiga", "spruce_log"), Map.entry("savanna", "acacia_sapling"),
			Map.entry("savanna_plateau", "acacia_log"), Map.entry("windswept_savanna", "coarse_dirt"),
			Map.entry("windswept_hills", "stone"), Map.entry("windswept_gravelly_hills", "gravel"),
			Map.entry("windswept_forest", "oak_log"), Map.entry("jungle", "jungle_sapling"),
			Map.entry("sparse_jungle", "cocoa_beans"), Map.entry("bamboo_jungle", "bamboo"),
			Map.entry("badlands", "red_sand"), Map.entry("eroded_badlands", "terracotta"),
			Map.entry("wooded_badlands", "orange_terracotta"), Map.entry("meadow", "azure_bluet"),
			Map.entry("cherry_grove", "cherry_sapling"), Map.entry("grove", "snowball"),
			Map.entry("snowy_slopes", "powder_snow_bucket"), Map.entry("frozen_peaks", "blue_ice"),
			Map.entry("jagged_peaks", "snow"), Map.entry("stony_peaks", "calcite"),
			Map.entry("river", "water_bucket"), Map.entry("frozen_river", "ice"),
			Map.entry("beach", "sand"), Map.entry("snowy_beach", "snow"),
			Map.entry("stony_shore", "cobblestone"), Map.entry("warm_ocean", "brain_coral"),
			Map.entry("lukewarm_ocean", "tropical_fish"), Map.entry("deep_lukewarm_ocean", "pufferfish"),
			Map.entry("ocean", "cod"), Map.entry("deep_ocean", "prismarine"),
			Map.entry("cold_ocean", "salmon"), Map.entry("deep_cold_ocean", "kelp"),
			Map.entry("frozen_ocean", "ice"), Map.entry("deep_frozen_ocean", "blue_ice"),
			Map.entry("mushroom_fields", "red_mushroom"), Map.entry("dripstone_caves", "pointed_dripstone"),
			Map.entry("lush_caves", "moss_block"), Map.entry("deep_dark", "sculk"),
			Map.entry("sulfur_caves", "sulfur"), Map.entry("nether_wastes", "netherrack"),
			Map.entry("warped_forest", "warped_fungus"), Map.entry("crimson_forest", "crimson_fungus"),
			Map.entry("soul_sand_valley", "soul_sand"), Map.entry("basalt_deltas", "basalt"),
			Map.entry("the_end", "dragon_head"), Map.entry("end_highlands", "chorus_flower"),
			Map.entry("end_midlands", "chorus_fruit"), Map.entry("small_end_islands", "end_stone"),
			Map.entry("end_barrens", "end_stone_bricks"), Map.entry("the_void", "barrier"));

	static ItemStack of(String biome, int dim) {
		String path = biome.substring(biome.indexOf(':') + 1);
		ItemStack stack = item(EXACT.getOrDefault(path, ""));
		if (!stack.isEmpty()) return stack;
		// Biomas novos ou de outros mods
		String fallback = path.contains("cave") ? "stone" : path.contains("ocean") ? "water_bucket"
				: path.contains("forest") ? "oak_sapling" : dim == 1 ? "netherrack" : dim == 2 ? "end_stone"
				: "grass_block";
		return item(fallback);
	}

	private static ItemStack item(String name) {
		if (name.isEmpty()) return ItemStack.EMPTY;
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", name)));
	}
}
