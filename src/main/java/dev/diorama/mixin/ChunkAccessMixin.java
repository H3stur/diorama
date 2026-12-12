package dev.diorama.mixin;

import dev.diorama.share.ShareServer;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks a chunk unsaved the first time vanilla counts player time in it. Vanilla increments
 * {@code InhabitedTime} without marking the chunk unsaved, so a chunk saved right after generation
 * (at view distance, before a player got close) keeps {@code InhabitedTime = 0} on disk unless a
 * block changes in it — leaving visited land off the shared map and web map.
 */
@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin {
	@Shadow
	private long inhabitedTime;

	@Shadow
	public abstract void markUnsaved();

	@Inject(method = "incrementInhabitedTime", at = @At("TAIL"))
	private void diorama$markVisitedUnsaved(CallbackInfo ci) {
		if (this.inhabitedTime == 1L && ShareServer.tracksVisited()) {
			this.diorama$markUnsaved();
		}
	}

	@Unique
	private void diorama$markUnsaved() {
		this.markUnsaved();
	}
}
