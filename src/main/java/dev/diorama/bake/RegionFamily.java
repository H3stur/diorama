package dev.diorama.bake;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The families of biomes the region borders overlay groups neighbouring biomes into: a region is
 * a stretch of land, or sea, whose biomes share a family. Worked out from the game's biome tags
 * and climate, so modded biomes that tag themselves join the right family.
 *
 * <p>Rivers, beaches, shores and cave biomes belong to no family: the regions round them close
 * over them, so a region border runs along a river rather than ringing it. Outside the Overworld
 * each biome is a region of its own.
 */
public enum RegionFamily {
	OCEAN,
	MOUNTAINS,
	ARID,
	SAVANNA,
	JUNGLE,
	SNOWY,
	TAIGA,
	FOREST,
	WETLAND,
	MUSHROOM,
	PLAINS;

	/** In {@link #KEYS} for a biome of no family: the map holds no nulls. */
	private static final Object NONE = new Object();
	private static final ConcurrentHashMap<Biome, Object> KEYS = new ConcurrentHashMap<>();

	/**
	 * What a region of this biome is told apart by: its family, or outside the Overworld the biome
	 * itself; null for a biome of no family. Any thread.
	 */
	public static @Nullable Object key(Holder<Biome> holder) {
		Object key = KEYS.get(holder.value());
		if (key == null) {
			key = classify(holder);
			KEYS.put(holder.value(), key);
		}
		return key == NONE ? null : key;
	}

	private static final ConcurrentHashMap<String, Object> NAMED = new ConcurrentHashMap<>();

	/**
	 * {@link #key} for a biome by its name, like {@code minecraft:forest}, looked up in
	 * {@code registry}; null for one of no family, or one the game doesn't have. Any thread.
	 */
	public static @Nullable Object key(String name, Registry<Biome> registry) {
		Object key = NAMED.get(name);
		if (key == null) {
			Identifier id = Identifier.tryParse(name);
			Holder<Biome> holder = null;
			if (id != null) {
				ResourceKey<Biome> biome = ResourceKey.create(Registries.BIOME, id);
				holder = registry.get(biome).orElse(null);
			}
			Object found = holder == null ? null : key(holder);
			key = found == null ? NONE : found;
			NAMED.put(name, key);
		}
		return key == NONE ? null : key;
	}

	/** The family a region key from {@link #key} stands for: a biome of its own is {@link #PLAINS}'s look. */
	public static RegionFamily of(Object key) {
		return key instanceof RegionFamily family ? family : PLAINS;
	}

	private static Object classify(Holder<Biome> holder) {
		String path = holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
		if (holder.is(BiomeTags.IS_RIVER) || holder.is(BiomeTags.IS_BEACH) || path.contains("shore")
			|| path.contains("cave") || path.equals("deep_dark")) {
			return NONE;
		}
		if (!holder.is(BiomeTags.IS_OVERWORLD)) {
			return holder.value();
		}
		Biome biome = holder.value();
		if (holder.is(BiomeTags.IS_OCEAN)) {
			return OCEAN;
		}
		if (path.contains("mushroom")) {
			return MUSHROOM;
		}
		if (holder.is(BiomeTags.IS_BADLANDS)) {
			return ARID;
		}
		if (holder.is(BiomeTags.IS_MOUNTAIN) || holder.is(BiomeTags.IS_HILL)) {
			return MOUNTAINS;
		}
		if (holder.is(BiomeTags.IS_JUNGLE)) {
			return JUNGLE;
		}
		if (holder.is(BiomeTags.IS_SAVANNA)) {
			return SAVANNA;
		}
		if (path.contains("swamp") || path.contains("marsh") || path.contains("bog")) {
			return WETLAND;
		}
		// Snowy plains, ice spikes and snowy taiga: where it snows, as the game decides.
		if (biome.getBaseTemperature() < 0.15F) {
			return SNOWY;
		}
		if (holder.is(BiomeTags.IS_TAIGA)) {
			return TAIGA;
		}
		if (holder.is(BiomeTags.IS_FOREST)) {
			return FOREST;
		}
		// Desert, and modded deserts: hot and rainless.
		if (!biome.hasPrecipitation() && biome.getBaseTemperature() >= 1.0F) {
			return ARID;
		}
		return PLAINS;
	}
}
