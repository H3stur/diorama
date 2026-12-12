package dev.diorama.test;

import dev.diorama.MapScreen;
import dev.diorama.MapSession;
import dev.diorama.Projection;
import dev.diorama.bake.TileKey;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * On a server, the map's tooltip names the biome of land the player has left ({@code seen-biomes}):
 * the client has no chunks there and no world save to read, so the biome comes from what the map
 * kept when the player was there, in the same session and after joining again.
 */
final class SeenBiomesTest {
	/** Far enough that nothing of the first place stays loaded. */
	private static final int AWAY = 3000;

	private SeenBiomesTest() {
	}

}
