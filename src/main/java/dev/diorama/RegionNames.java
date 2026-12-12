package dev.diorama;

import dev.diorama.bake.RegionFamily;
import dev.diorama.data.ChunkSnapshot;
import dev.diorama.render.MapLevel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The regions of the region borders overlay, found in the chunks a map holds, each with a made-up
 * name and the spot to write it: the one deepest inside it.
 *
 * <p>A region is a stretch of {@link #CELL}-block cells of one {@link RegionFamily#key}, joined
 * side to side, rivers and beaches given to the nearest family as the border drawing does. Its name
 * comes from the world, its family and the cell of it that hashes lowest, so it stays the same from
 * one visit to the next, and as the region grows only a newly seen cell that hashes lower still
 * renames it: rarer the bigger it is.
 *
 * <p>Found again in the background every few seconds while the map is open.
 */
public final class RegionNames {
	/** Blocks across a cell. */
	static final int CELL = 8;
	/** Cells across a chunk. */
	private static final int PER_CHUNK = 16 / CELL;
	/** A region smaller than this many cells gets no name. */
	private static final int MIN_CELLS = 24;
	private static final long REFRESH_MS = 3000;

	/** A name to write at world block {@code x, y, z}, for a region of {@code cells} cells. */
	public record Label(int x, int y, int z, int cells, Component name) {}

	private static @Nullable MapLevel level;
	private static long seed;
	private static long foundAt;
	private static @Nullable CompletableFuture<List<Label>> finding;
	private static List<Label> labels = List.of();

	private RegionNames() {}

	/**
	 * The regions in the chunks {@code map} holds, as last found; starts finding them again when
	 * that was a while ago, or for another map. Client thread.
	 */
	public static List<Label> of(MapLevel map, long worldSeed) {
		long now = System.currentTimeMillis();
		CompletableFuture<List<Label>> running = finding;
		if (running != null && running.isDone()) {
			finding = null;
			if (level == map && seed == worldSeed) {
				labels = running.getNow(List.of());
			}
		}
		if (level != map || seed != worldSeed) {
			level = map;
			seed = worldSeed;
			labels = List.of();
			foundAt = 0;
		}
		if (finding == null && now - foundAt >= REFRESH_MS) {
			foundAt = now;
			Map<Long, ChunkSnapshot> chunks = map.chunksNow();
			finding = CompletableFuture.supplyAsync(() -> find(chunks, worldSeed));
		}
		return labels;
	}

	/** Forgets the regions found, for a map that's closing. */
	public static void clear() {
		level = null;
		labels = List.of();
		finding = null;
	}

	static List<Label> find(Map<Long, ChunkSnapshot> chunks, long worldSeed) {
		if (chunks.isEmpty()) {
			return List.of();
		}
		int minCx = Integer.MAX_VALUE;
		int minCz = Integer.MAX_VALUE;
		int maxCx = Integer.MIN_VALUE;
		int maxCz = Integer.MIN_VALUE;
		for (ChunkSnapshot chunk : chunks.values()) {
			minCx = Math.min(minCx, chunk.chunkX);
			minCz = Math.min(minCz, chunk.chunkZ);
			maxCx = Math.max(maxCx, chunk.chunkX);
			maxCz = Math.max(maxCz, chunk.chunkZ);
		}
		int width = (maxCx - minCx + 1) * PER_CHUNK;
		int depth = (maxCz - minCz + 1) * PER_CHUNK;
		int originX = minCx * 16;
		int originZ = minCz * 16;
		// Per cell: its region key's number in keys, -1 for a river or the like, -2 where nothing's held.
		int[] cell = new int[width * depth];
		int[] height = new int[width * depth];
		java.util.Arrays.fill(cell, -2);
		List<Object> keys = new ArrayList<>();
		List<String> keyNames = new ArrayList<>();
		Map<Object, Integer> numbers = new HashMap<>();
		for (ChunkSnapshot chunk : chunks.values()) {
			for (int a = 0; a < PER_CHUNK; a++) {
				for (int b = 0; b < PER_CHUNK; b++) {
					int x = chunk.chunkX * 16 + a * CELL + CELL / 2;
					int z = chunk.chunkZ * 16 + b * CELL + CELL / 2;
					int y = chunk.surface(x, z);
					if (y == Integer.MIN_VALUE) {
						continue;
					}
					int i = ((z - originZ) / CELL) * width + (x - originX) / CELL;
					height[i] = y;
					Holder<Biome> biome = chunk.knownNoiseBiome(x >> 2, (y + 1) >> 2, z >> 2);
					if (biome == null) {
						continue;
					}
					Object key = RegionFamily.key(biome);
					if (key == null) {
						cell[i] = -1;
						continue;
					}
					Integer number = numbers.get(key);
					if (number == null) {
						number = keys.size();
						numbers.put(key, number);
						keys.add(key);
						keyNames.add(key instanceof RegionFamily family ? family.name()
							: biome.unwrapKey().map(k -> k.identifier().toString()).orElse("?"));
					}
					cell[i] = number;
				}
			}
		}
		fillRivers(cell, width, depth);
		// Regions: cells of one key joined side to side.
		int[] region = new int[cell.length];
		java.util.Arrays.fill(region, -1);
		List<Label> found = new ArrayList<>();
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		List<Integer> members = new ArrayList<>();
		int count = 0;
		for (int start = 0; start < cell.length; start++) {
			if (cell[start] < 0 || region[start] >= 0) {
				continue;
			}
			int key = cell[start];
			members.clear();
			region[start] = count;
			queue.add(start);
			while (!queue.isEmpty()) {
				int i = queue.poll();
				members.add(i);
				int cx = i % width;
				int cz = i / width;
				for (int d = 0; d < 4; d++) {
					int nx = cx + (d == 0 ? -1 : d == 1 ? 1 : 0);
					int nz = cz + (d == 2 ? -1 : d == 3 ? 1 : 0);
					if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
						continue;
					}
					int n = nz * width + nx;
					if (cell[n] == key && region[n] < 0) {
						region[n] = count;
						queue.add(n);
					}
				}
			}
			Label label = label(members, region, count, width, depth, originX, originZ, height, worldSeed, keys.get(key), keyNames.get(key));
			if (label != null) {
				found.add(label);
			}
			count++;
		}
		// The biggest first: drawing gives way to them.
		found.sort((p, q) -> Integer.compare(q.cells(), p.cells()));
		return found;
	}

	/** Gives each river or beach cell the key of the nearest cell that has one, as the border drawing does. */
	private static void fillRivers(int[] cell, int width, int depth) {
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		for (int i = 0; i < cell.length; i++) {
			if (cell[i] >= 0) {
				queue.add(i);
			}
		}
		while (!queue.isEmpty()) {
			int i = queue.poll();
			int cx = i % width;
			int cz = i / width;
			for (int d = 0; d < 4; d++) {
				int nx = cx + (d == 0 ? -1 : d == 1 ? 1 : 0);
				int nz = cz + (d == 2 ? -1 : d == 3 ? 1 : 0);
				if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
					continue;
				}
				int n = nz * width + nx;
				if (cell[n] == -1) {
					cell[n] = cell[i];
					queue.add(n);
				}
			}
		}
	}

	/** The region's name, at its cell farthest from any other region or the edge of what's held; null for one too small. */
	private static @Nullable Label label(List<Integer> members, int[] region, int number, int width, int depth, int originX, int originZ,
		int[] height, long worldSeed, Object key, String keyName) {
		if (members.size() < MIN_CELLS) {
			return null;
		}
		// Distance in from the region's edge, outward from its edge cells.
		Map<Integer, Integer> inward = new HashMap<>();
		ArrayDeque<Integer> queue = new ArrayDeque<>();
		long anchor = Long.MAX_VALUE;
		for (int i : members) {
			int cx = i % width;
			int cz = i / width;
			anchor = Math.min(anchor, mix(worldSeed ^ mix((originX / CELL + cx) * 0x9E3779B97F4A7C15L + (originZ / CELL + cz))));
			boolean edge = cx == 0 || cz == 0 || cx == width - 1 || cz == depth - 1
				|| region[i - 1] != number || region[i + 1] != number || region[i - width] != number || region[i + width] != number;
			if (edge) {
				inward.put(i, 0);
				queue.add(i);
			}
		}
		int best = members.get(0);
		int bestDistance = -1;
		while (!queue.isEmpty()) {
			int i = queue.poll();
			int distance = inward.get(i);
			if (distance > bestDistance) {
				bestDistance = distance;
				best = i;
			}
			int cx = i % width;
			int cz = i / width;
			for (int d = 0; d < 4; d++) {
				int nx = cx + (d == 0 ? -1 : d == 1 ? 1 : 0);
				int nz = cz + (d == 2 ? -1 : d == 3 ? 1 : 0);
				if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
					continue;
				}
				int n = nz * width + nx;
				if (region[n] == number && !inward.containsKey(n)) {
					inward.put(n, distance + 1);
					queue.add(n);
				}
			}
		}
		if (bestDistance < 2) {
			return null;
		}
		long hash = mix(anchor ^ keyName.hashCode());
		int x = originX + (best % width) * CELL + CELL / 2;
		int z = originZ + (best / width) * CELL + CELL / 2;
		return new Label(x, height[best], z, members.size(), name(hash, key));
	}

	private static final String[] STARTS = {
		"Ash", "Bel", "Cor", "Dun", "El", "Fal", "Gil", "Har", "Ith", "Kel", "Lor", "Mor", "Nor", "Os", "Pel", "Quen", "Ros",
		"Sil", "Tor", "Ul", "Val", "Wyn", "Yr", "Zan", "Bram", "Cal", "Dra", "Glen", "Hol", "Ral", "Thal", "Ven", "Ar", "Ered", "Mire", "Sto"
	};
	private static final String[] MIDDLES = {"", "", "", "a", "e", "i", "o", "an", "en", "ar", "el", "or"};
	private static final String[] ENDS = {
		"dor", "wen", "mar", "holt", "ford", "mere", "wick", "stead", "ra", "ia", "on", "eth", "is", "grim", "lin", "dell", "moor",
		"thas", "garde", "rath", "by", "ton", "vane", "sk"
	};
	/** Name patterns per family, the lang keys' last part. */
	private static final int PATTERNS = 2;

	/** A made-up place name from the hash, worded for the region's family. */
	static Component name(long hash, Object key) {
		String word = STARTS[(int) Long.remainderUnsigned(hash, STARTS.length)]
			+ MIDDLES[(int) Long.remainderUnsigned(hash >>> 16, MIDDLES.length)]
			+ ENDS[(int) Long.remainderUnsigned(hash >>> 32, ENDS.length)];
		String family = key instanceof RegionFamily f ? f.name().toLowerCase(Locale.ROOT) : "other";
		int pattern = (int) Long.remainderUnsigned(hash >>> 48, PATTERNS);
		return Component.translatableWithFallback("diorama.region." + family + "." + pattern, "%s", word);
	}

	/** SplitMix64's finaliser: a well-spread hash of {@code z}. */
	private static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}
}
