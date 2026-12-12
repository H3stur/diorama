package dev.diorama.render;

import dev.diorama.Facing;
import dev.diorama.Projection;
import dev.diorama.bake.BorderField;
import dev.diorama.bake.RegionFamily;
import dev.diorama.bake.TileKey;
import dev.diorama.data.SeenBiomes;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * Paints biome or region borders over a tile from the biomes seen at the surface
 * ({@link SeenBiomes}), as {@link OverlayPaint} paints a server's overlays: by the block each pixel
 * shows. For the tiles whose bake didn't draw them, which is every overview tile and every tile
 * read from the save, so the borders show however far out the map is zoomed.
 *
 * <p>Each pixel takes the smoothed biome or region ({@link BorderField}) where it meets the ground,
 * and a border goes where two pixels side by side differ. Going by pixels on screen, the line
 * follows a border up a slope and round a hill without a gap, wherever the ground it crosses shows.
 */
final class BorderPaint {
	private static final int SIZE = Projection.TILE_PIXELS;
	private static final int UNKNOWN = Integer.MIN_VALUE;
	private static final int LINE = 0xE6FFFFFF;
	/** In {@link Cells}' memo for a cell with no key. */
	private static final Object NONE = new Object();

	private BorderPaint() {
	}

	/** What to paint borders from: biomes or regions, and the biomes seen. */
	record State(boolean regions, SeenBiomes biomes, Registry<Biome> registry, long revision) {
	}

	/**
	 * ABGR pixels for the borders over the tile, or null where none crosses it. {@code north} and
	 * {@code south} are the tiles above and below, so a border along the tile's top or bottom shows.
	 */
	static int @Nullable [] paint(OverlayPaint.Ground tile, OverlayPaint.Ground north, OverlayPaint.Ground south, State state) {
		TileKey key = tile.key();
		Facing facing = Projection.facing();
		Cells cells = new Cells(state);
		BorderField field = new BorderField();
		// Rows -1 and SIZE are the bottom row of the tile above and the top row of the one below.
		Object[] labels = new Object[(SIZE + 2) * SIZE];
		double perPixel = key.units() / SIZE;
		for (int row = -1; row <= SIZE; row++) {
			OverlayPaint.Ground ground = row < 0 ? north : row == SIZE ? south : tile;
			int py = row < 0 ? SIZE - 1 : row == SIZE ? 0 : row;
			for (int px = 0; px < SIZE; px++) {
				int z = ground.isEmpty() ? UNKNOWN : ground.z(px, py);
				if (z == UNKNOWN) {
					continue;
				}
				// The pixel's column, and the middle of the block its row meets, in quarter blocks.
				int sx = (int) Math.floor((key.minU() + (px + 0.5) * perPixel) * 4);
				int sz = z * 4 + 2;
				labels[(row + 1) * SIZE + px] = field.smoothed(cells, facing.worldBlockX(sx, sz), facing.worldBlockZ(sx, sz), state.regions());
			}
		}
		boolean[] line = new boolean[SIZE * SIZE];
		boolean any = false;
		for (int row = -1; row < SIZE; row++) {
			for (int px = 0; px < SIZE; px++) {
				Object here = labels[(row + 1) * SIZE + px];
				if (here == null) {
					continue;
				}
				Object right = px + 1 < SIZE ? labels[(row + 1) * SIZE + px + 1] : null;
				if (row >= 0 && right != null && !Objects.equals(here, right)) {
					line[row * SIZE + px] = true;
					line[row * SIZE + px + 1] = true;
					any = true;
				}
				Object below = labels[(row + 2) * SIZE + px];
				if (below != null && !Objects.equals(here, below)) {
					if (row >= 0) {
						line[row * SIZE + px] = true;
					}
					if (row + 1 < SIZE) {
						line[(row + 1) * SIZE + px] = true;
					}
					any = true;
				}
			}
		}
		if (!any) {
			return null;
		}
		// Detailed tiles widen the line a pixel each way, as a baked border is drawn (MapTile.drawOverlay).
		int grow = key.lod() == 0 ? 1 : 0;
		int[] pixels = new int[SIZE * SIZE];
		for (int py = 0; py < SIZE; py++) {
			for (int px = 0; px < SIZE; px++) {
				if (!line[py * SIZE + px]) {
					continue;
				}
				for (int dy = -grow; dy <= grow; dy++) {
					for (int dx = -grow; dx <= grow; dx++) {
						int x = px + dx;
						int y = py + dy;
						if (x >= 0 && y >= 0 && x < SIZE && y < SIZE) {
							pixels[y * SIZE + x] = LINE;
						}
					}
				}
			}
		}
		return pixels;
	}

	/** The cells' keys from the biomes seen: the biome's name, or its region. Remembers each cell, as neighbouring pixels share them. */
	private static final class Cells implements BorderField.Cells {
		private final State state;
		private final Map<Long, Object> memo = new HashMap<>();

		Cells(State state) {
			this.state = state;
		}

		@Override
		public @Nullable Object key(int quartX, int quartZ) {
			long at = (long) quartX << 32 | (quartZ & 0xFFFFFFFFL);
			Object key = this.memo.get(at);
			if (key == null) {
				String name = this.state.biomes().atCell(quartX, quartZ);
				Object found = name == null ? null : this.state.regions() ? RegionFamily.key(name, this.state.registry()) : name;
				key = found == null ? NONE : found;
				this.memo.put(at, key);
			}
			return key == NONE ? null : key;
		}
	}
}
