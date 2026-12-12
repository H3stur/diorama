package dev.diorama.bake;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The smoothed biome, or region, at a point, which biome and region borders are drawn along: the
 * key with most weight among the 4-block biome cells round the point, each weighted by how near it
 * is. With the four nearest, weighted bilinearly, the borders are smooth curves through the cells
 * rather than the game's ragged per-block biomes. One per thread.
 */
public final class BorderField {
	/** What a border tells apart, for each 4-block cell at its place in the world: null where it isn't known, or counts for nothing. */
	public interface Cells {
		@Nullable Object key(int quartX, int quartZ);
	}

	private final Object[] seen = new Object[16];
	private final double[] weights = new double[16];

	/**
	 * The key with most weight at the middle of world-space sample {@code sx, sz}, a cell a quarter
	 * of a block across, among the cells less than {@code reach} cells from it: a reach of 1 is the
	 * four round it. A cell stands at its block {@code 4q + 2}, where BiomeManager's zoom puts it.
	 * Null where none of them has a key.
	 */
	public @Nullable Object at(Cells cells, int sx, int sz, int reach) {
		// Sample middles are (s + 0.5) / 4 blocks; cells stand at the middle of block 4q + 2, 4q + 2.5.
		double u = (sx - 9.5) / 16.0;
		double v = (sz - 9.5) / 16.0;
		int qx = (int) Math.floor(u);
		int qz = (int) Math.floor(v);
		int count = 0;
		for (int cz = qz - reach + 1; cz <= qz + reach; cz++) {
			double wz = reach - Math.abs(v - cz);
			for (int cx = qx - reach + 1; cx <= qx + reach; cx++) {
				double wx = reach - Math.abs(u - cx);
				if (wx <= 0 || wz <= 0) {
					continue;
				}
				Object key = cells.key(cx, cz);
				if (key == null) {
					continue;
				}
				int k = 0;
				while (k < count && !Objects.equals(this.seen[k], key)) {
					k++;
				}
				if (k == count) {
					this.seen[count] = key;
					this.weights[count] = 0;
					count++;
				}
				this.weights[k] += wx * wz;
			}
		}
		Object best = null;
		double most = -1;
		for (int k = 0; k < count; k++) {
			if (this.weights[k] > most) {
				most = this.weights[k];
				best = this.seen[k];
			}
		}
		return best;
	}

	/**
	 * {@link #at}, and for regions, where every cell round the point is a river or beach, the
	 * strongest a cell further out: the regions either side meet over it.
	 */
	public @Nullable Object smoothed(Cells cells, int sx, int sz, boolean regions) {
		Object key = this.at(cells, sx, sz, 1);
		return key == null && regions ? this.at(cells, sx, sz, 2) : key;
	}
}
