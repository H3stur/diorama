package dev.diorama.bake;

import dev.diorama.Facing;
import dev.diorama.data.ChunkSnapshot;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * Where on a block's face the biome or region borders overlay draws, as a {@link #SAMPLES} by
 * {@link #SAMPLES} grid, a sample per pixel across at the map's scale.
 *
 * <p>The game's per-block biome scatters each 4-block biome cell by up to two blocks either way
 * (BiomeManager's fuzzed zoom), so a border traced along block edges is ragged and full of
 * one-block islands. Here the biome at a point is instead the one with most weight among the four
 * nearest biome cells, weighted bilinearly: the borders this gives are smooth curves through the
 * same cells, without gaps, and come out the same whichever faces happen to show. A sample is on a
 * border when a neighbouring sample has another biome, so the line straddles it.
 *
 * <p>Biomes are looked up in world space, so a turned map draws the same borders. One per bake: it
 * remembers the last block, since a block covers several pixels.
 */
final class BiomeEdges implements BorderField.Cells {
	/** Samples across a block each way: {@link dev.diorama.Projection#PIXELS_PER_UNIT}. */
	static final int SAMPLES = 4;
	/** Samples in a row of {@link #labels}: a block's, and one more each side. */
	private static final int ROW = SAMPLES + 2;

	/** Most blocks a step can hide ground behind it for {@link #mask} to look, below its top. */
	private static final int MAX_DROP = 16;

	private final VoxelReader reader;
	private final Looks looks;
	/** Whether samples are told apart by region ({@link RegionFamily#key}) rather than by biome. */
	private final boolean regions;
	private final @Nullable Object[] labels = new Object[ROW * ROW];
	private final BorderField field = new BorderField();
	/** The y, in cells, {@link #key} reads biomes at. */
	private int quartY;
	private @Nullable ChunkSnapshot chunk;
	private int lastX = Integer.MIN_VALUE;
	private int lastY;
	private int lastZ;
	private boolean lastTop;
	private int lastMask;
	/**
	 * Smoothed samples, and the cells' keys, already worked out, by where they are: neighbouring
	 * blocks share their edge samples, and the ground hidden behind each block of a hill or a
	 * tree's crown is most of the next one's. Only known answers are kept, as a cell one chunk's
	 * snapshot doesn't reach may be in the next one's.
	 */
	private final Memo samples = new Memo();
	private final Memo cells = new Memo();

	BiomeEdges(VoxelReader reader, Looks looks, boolean regions) {
		this.reader = reader;
		this.looks = looks;
		this.regions = regions;
	}

	/** The bit in a {@link #mask} for the sample at {@code fx, fz} in the block, each from 0 to 1. */
	static int bit(double fx, double fz) {
		int i = Math.max(0, Math.min(SAMPLES - 1, (int) Math.floor(fx * SAMPLES)));
		int j = Math.max(0, Math.min(SAMPLES - 1, (int) Math.floor(fz * SAMPLES)));
		return 1 << (j * SAMPLES + i);
	}

	/**
	 * The samples of the top ({@code top}) or south face of the solid block at turned-space
	 * {@code x, y, z} on a biome border, bit {@code j * SAMPLES + i} for the {@code i}th sample from
	 * the west and {@code j}th from the north. None where biomes aren't known.
	 *
	 * <p>A top face reads biomes in the air above it, where the player would stand. A side face
	 * has only its south row, the one along its top edge, and only borders crossing it, so a border
	 * meeting a cliff runs down it rather than painting it. But the top block of a wall reads
	 * biomes as its top face does and takes borders along its edge too, which joins up a border
	 * following a slope from one step's top to the next.
	 *
	 * <p>The map looks from the south, so a step hides the ground just north of it, and the ground
	 * seen beside a raised block's west or east edge lies further north than the edge. A border
	 * between the two is marked along the edge, so the line bridges the step, or runs round a
	 * tree's crown, rather than stopping at it.
	 */
	int mask(int x, int y, int z, boolean top) {
		if (x == this.lastX && y == this.lastY && z == this.lastZ && top == this.lastTop) {
			return this.lastMask;
		}
		this.lastX = x;
		this.lastY = y;
		this.lastZ = z;
		this.lastTop = top;
		this.lastMask = 0;
		boolean wallTop = !top && !this.solid(x, y + 1, z);
		ChunkSnapshot snapshot = this.reader.snapshot(x, z);
		if (snapshot == null) {
			return 0;
		}
		// The chunk's snapshot holds its neighbours' biomes too, which the samples reach into.
		this.chunk = snapshot.chunk();
		Facing facing = dev.diorama.Projection.facing();
		int quartY = (top || wallTop ? y + 1 : y) >> 2;
		for (int j = -1; j <= SAMPLES; j++) {
			for (int i = -1; i <= SAMPLES; i++) {
				this.labels[(j + 1) * ROW + i + 1] = this.sample(facing, x * SAMPLES + i, quartY, z * SAMPLES + j);
			}
		}
		int mask = 0;
		for (int j = 0; j < SAMPLES; j++) {
			if (!top && j != SAMPLES - 1) {
				continue;
			}
			for (int i = 0; i < SAMPLES; i++) {
				int at = (j + 1) * ROW + i + 1;
				Object here = this.labels[at];
				if (here == null) {
					continue;
				}
				boolean border = differs(here, this.labels[at - 1]) || differs(here, this.labels[at + 1]);
				if (top || wallTop) {
					border |= differs(here, this.labels[at - ROW]) || differs(here, this.labels[at + ROW]);
				}
				if (border) {
					mask |= 1 << (j * SAMPLES + i);
				}
			}
		}
		if (top) {
			mask |= this.hidden(facing, x, y, z, quartY);
		}
		this.lastMask = mask;
		return mask;
	}

	/**
	 * The samples along the north, west and east edges of the top face of the block at
	 * {@code x, y, z} that meet another biome on the ground seen just past that edge. Where the
	 * ground beyond an edge is lower, what shows beside the edge on the map lies further north
	 * than the edge itself (TallChunks: v = z sin - y cos), and a border between the two would
	 * otherwise stop at the edge.
	 */
	private int hidden(Facing facing, int x, int y, int z, int quartY) {
		double depth = dev.diorama.Projection.cos() / dev.diorama.Projection.sin() * SAMPLES;
		int mask = 0;
		int north = this.rows(x, y, z - 1, depth);
		if (north > 0) {
			for (int i = 0; i < SAMPLES; i++) {
				if (this.meets(facing, ROW + i + 1, x * SAMPLES + i, z * SAMPLES - 2, north - 2, quartY)) {
					mask |= 1 << i;
				}
			}
		}
		int west = this.rows(x - 1, y, z, depth);
		int east = this.rows(x + 1, y, z, depth);
		for (int j = 0; j < SAMPLES; j++) {
			if (west > 0 && this.meets(facing, (j + 1) * ROW + 1, x * SAMPLES - 1, z * SAMPLES + j, west, quartY)) {
				mask |= 1 << (j * SAMPLES);
			}
			if (east > 0 && this.meets(facing, (j + 1) * ROW + SAMPLES, x * SAMPLES + SAMPLES, z * SAMPLES + j, east, quartY)) {
				mask |= 1 << (j * SAMPLES + SAMPLES - 1);
			}
		}
		return mask;
	}

	/**
	 * Samples north of a top face's edge the map shows beside it, past the column at {@code x, z}
	 * whose ground is that much lower than the top at {@code y + 1}: 0 where it isn't lower, or is
	 * too far down to say.
	 */
	private int rows(int x, int y, int z, double depthPerBlock) {
		int drop = 0;
		while (drop < MAX_DROP && !this.solid(x, y - drop, z)) {
			drop++;
		}
		return drop == 0 || drop == MAX_DROP ? 0 : Math.min(MAX_DROP * SAMPLES, (int) Math.ceil(drop * depthPerBlock));
	}

	/**
	 * Whether the sample at {@code labels[at]} has another biome than one of the samples from
	 * {@code sx, sz} north to {@code sz - rows}.
	 */
	private boolean meets(Facing facing, int at, int sx, int sz, int rows, int quartY) {
		Object here = this.labels[at];
		if (here == null) {
			return false;
		}
		for (int k = 0; k <= rows; k++) {
			if (differs(here, this.sample(facing, sx, quartY, sz - k))) {
				return true;
			}
		}
		return false;
	}

	/** Whether the block is one the map draws as solid; false where it isn't known. */
	private boolean solid(int x, int y, int z) {
		int state = this.reader.state(x, y, z);
		return state != VoxelReader.UNKNOWN && this.looks.kind[state] == Looks.SOLID;
	}

	/** The smoothed biome or region ({@link BorderField}) at turned-space sample {@code sx, sz}: a quarter-block cell, which turns into world space as blocks do. */
	private @Nullable Object sample(Facing facing, int sx, int quartY, int sz) {
		int wx = facing.worldBlockX(sx, sz);
		int wz = facing.worldBlockZ(sx, sz);
		long at = Memo.at(wx, quartY, wz);
		Object known = this.samples.get(at);
		if (known != null) {
			return known == Memo.NONE ? null : known;
		}
		this.quartY = quartY;
		Object key = this.field.smoothed(this, wx, wz, this.regions);
		if (key != null) {
			this.samples.put(at, key);
		}
		return key;
	}

	@Override
	public @Nullable Object key(int quartX, int quartZ) {
		long at = Memo.at(quartX, this.quartY, quartZ);
		Object known = this.cells.get(at);
		if (known != null) {
			return known == Memo.NONE ? null : known;
		}
		Holder<Biome> holder = this.chunk.knownNoiseBiome(quartX, this.quartY, quartZ);
		if (holder == null) {
			return null;
		}
		Object key = this.regions ? RegionFamily.key(holder) : holder.value();
		// A river or beach, which has no region: known, unlike a cell out of reach.
		this.cells.put(at, key == null ? Memo.NONE : key);
		return key;
	}

	/** A small table of answers by place, the newest kept where two land on one slot. */
	private static final class Memo {
		/** Kept for an answer that is known to be none. */
		static final Object NONE = new Object();
		private static final int SIZE = 1 << 12;
		private final long[] keys = new long[SIZE];
		private final @Nullable Object[] values = new Object[SIZE];

		/** {@code x, z} and {@code y}, packed; never 0, which marks an empty slot. */
		static long at(int x, int y, int z) {
			return ((long) x & 0x3FFFFFF) | ((long) z & 0x3FFFFFF) << 26 | ((long) y & 0x7FF) << 52 | 1L << 63;
		}

		@Nullable Object get(long at) {
			int slot = slot(at);
			return this.keys[slot] == at ? this.values[slot] : null;
		}

		void put(long at, Object value) {
			int slot = slot(at);
			this.keys[slot] = at;
			this.values[slot] = value;
		}

		private static int slot(long at) {
			long h = at * 0x9E3779B97F4A7C15L;
			return (int) (h >>> (64 - 12));
		}
	}

	private static boolean differs(Object here, @Nullable Object other) {
		return other != null && other != here;
	}
}
