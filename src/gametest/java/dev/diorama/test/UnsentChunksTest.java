package dev.diorama.test;

import dev.diorama.Diorama;
import dev.diorama.MapScreen;
import dev.diorama.MapSession;
import dev.diorama.Projection;
import dev.diorama.bake.TileKey;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * A house built on a server shows on the map even when the map's rays down to its roof cross
 * chunks the server never sends while the player stands by it ({@code unsent-chunks}, #272).
 *
 * <p>Rays start at the top of the tallest chunk around a tile, so a tall pillar beside the house
 * sends the rays down to its roof through chunks five or six south of it. With the server's view
 * distance at 4, those are only sent while the player stands south of the house. The ground there
 * gets mapped from the south first, then the player comes back in a new session north of it and
 * the house goes up. The rays' path through the unsent chunks is air in the saved map, and the
 * map has to say so instead of keeping the ground it saved before.
 */
final class UnsentChunksTest {
	private static final int SIZE = 7;
	/** Above the trees around, so none shades the roof. */
	private static final int WALL = 10;

	private UnsentChunksTest() {
	}


	private static void waitForMap(ClientGameTestContext context) {
		context.waitFor(mc -> MapSession.get() != null && MapSession.get().map().chunkCount() > 60, 2400);
		context.waitTicks(100);
		DioramaClientTest.settle(context, 20);
	}

	private static int roofPixel(ClientGameTestContext context, int x, int y, int z) {
		return context.computeOnClient(mc -> pixelAt(x, y, z));
	}

	/** The saved map's pixel on the middle of a roof's top. Render thread. */
	private static int pixelAt(int x, int y, int z) {
		if (MapSession.get() == null || MapSession.get().map().savedMap() == null) {
			return 0;
		}
		double u = Projection.u(x + 0.5, z + 0.5);
		double v = Projection.v(x + 0.5, y + 1, z + 0.5);
		TileKey tile = new TileKey(TileKey.SURFACE, (int) Math.floor(u / Projection.TILE_UNITS), (int) Math.floor(v / Projection.TILE_UNITS));
		int px = Math.floorMod((int) Math.floor(u * Projection.PIXELS_PER_UNIT), Projection.TILE_PIXELS);
		int py = Math.floorMod((int) Math.floor(v * Projection.PIXELS_PER_UNIT), Projection.TILE_PIXELS);
		int[] pixels = MapSession.get().map().savedMap().read(tile);
		return pixels == null ? 0 : pixels[py * Projection.TILE_PIXELS + px];
	}

	/** Red concrete, which no ground nearby is. */
	private static boolean red(int abgr) {
		if ((abgr >>> 24) == 0) {
			return false;
		}
		int r = abgr & 0xFF;
		int g = abgr >> 8 & 0xFF;
		int b = abgr >> 16 & 0xFF;
		return r >= 90 && r > 2 * g && r > 2 * b;
	}
}
