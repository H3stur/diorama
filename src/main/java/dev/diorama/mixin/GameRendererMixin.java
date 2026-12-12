package dev.diorama.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.diorama.waypoint.WorldProjection;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures the projection the world is drawn with, after view bobbing, the damage tilt and
 * nausea are applied, so waypoint labels can stay pinned to their spot in the world. It has to be
 * this frame's by the time the waypoints are laid out, or they trail a turning camera by a frame
 * (#399).
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	// The GPU bake experiment draws its tiles before the frame opens any pass, and a finished tile
	// goes up before the GUI is drawn. Taking one can free a texture the tile had, such as its night
	// light: the GUI keeps what it's handed until the end of the frame, so a frame mustn't take
	// tiles after it has started drawing it. The GUI is handed its draws in extract, before render.
	@Inject(method = "extract(Lnet/minecraft/client/DeltaTracker;Z)V", at = @At("HEAD"))
	private void diorama$gpuBakes(CallbackInfo ci) {
		boolean baked = dev.diorama.render.gpu.GpuTileBaker.frame();
		dev.diorama.MapSession.frame(baked);
		dev.diorama.addon.AddonView.frame();
	}

	@Shadow
	@Final
	private GameRenderState gameRenderState;

	@Shadow
	private void bobHurt(CameraRenderState cameraState, PoseStack poseStack) {
	}

	@Shadow
	private void bobView(CameraRenderState cameraState, PoseStack poseStack) {
	}


	// The GUI is laid out in extract, before renderLevel draws the world, so renderLevel's
	// projection would reach the waypoints a frame late. The frame's camera is already extracted
	// when the GUI's turn comes, so the projection is worked out here as renderLevel will from the
	// same state: the camera's, then the damage tilt and view bobbing, then nausea's skew.
	@Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
	private void diorama$captureWorldProjection(CallbackInfo ci, @Local(argsOnly = true) net.minecraft.client.DeltaTracker deltaTracker) {
		CameraRenderState cameraState = this.gameRenderState.levelRenderState.cameraRenderState;
		// Not before a world's camera has been extracted. A frame that doesn't draw the world
		// doesn't lay out the HUD either, so what's worked out from its left-over camera goes unused.
		if (!cameraState.initialized) {
			return;
		}
		Matrix4f projectionMatrix = new Matrix4f(cameraState.projectionMatrix);
		PoseStack bobStack = new PoseStack();
		this.bobHurt(cameraState, bobStack);
		if (this.gameRenderState.optionsRenderState.bobView) {
			this.bobView(cameraState, bobStack);
		}
		projectionMatrix.mul(bobStack.last().pose());
		var playerState = this.gameRenderState.levelRenderState.playerRenderState;
		float portal = playerState.portalEffectIntensity;
		float nausea = playerState.nauseaEffectIntensity;
		float spinningAngle = playerState.spinningEffectAngle;
		float screenEffectScale = this.gameRenderState.optionsRenderState.screenEffectScale;
		float spinning = Math.max(portal, nausea) * screenEffectScale * screenEffectScale;
		if (spinning > 0) {
			float skew = 5.0F / (spinning * spinning + 5.0F) - spinning * 0.04F;
			skew *= skew;
			Vector3f axis = new Vector3f(0, net.minecraft.util.Mth.SQRT_OF_TWO / 2, net.minecraft.util.Mth.SQRT_OF_TWO / 2);
			float angle = spinningAngle * (float) (Math.PI / 180.0);
			projectionMatrix.rotate(angle, axis);
			projectionMatrix.scale(1 / skew, 1, 1);
			projectionMatrix.rotate(-angle, axis);
		}
		WorldProjection.capture(projectionMatrix, cameraState.viewRotationMatrix, cameraState.pos);
	}
}
