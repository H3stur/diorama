package dev.diorama.mixin;

import dev.diorama.MapSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the map when server light for a chunk has been applied, which cave slices draw, and the
 * sky view keeps the block light of for the night. Hooks the
 * method that applies it; the packet handler only queues that work. Also tells it when a block
 * entity got new data, which is how a copycat being filled reaches the client.
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	@Inject(method = "applyLightData", at = @At("TAIL"))
	private void diorama$onLightApplied(int x, int z, ClientboundLightUpdatePacketData lightData, boolean scheduleRebuild, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			// The sections whose block light the server sent, or emptied.
			java.util.BitSet blockLight = (java.util.BitSet) lightData.blockYMask().clone();
			blockLight.or(lightData.emptyBlockYMask());
			MapSession.lightUpdated(mc.level, x, z, blockLight);
		}
	}

	// Only reached on the client thread: on the network thread the handler hands the packet over and
	// returns by throwing.
	@Inject(method = "handleBlockEntityData", at = @At("TAIL"))
	private void diorama$onBlockEntityData(ClientboundBlockEntityDataPacket packet, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			MapSession.blockEntityChanged(mc.level, packet.getPos());
		}
	}

}
