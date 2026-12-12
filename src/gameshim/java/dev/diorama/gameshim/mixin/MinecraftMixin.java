package dev.diorama.gameshim.mixin;

import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.diorama.gameshim.GameShim;
import dev.diorama.gameshim.ShimThreading;
import dev.diorama.gameshim.WindowHooks;
import net.minecraft.client.Minecraft;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
	@Shadow
	@Final
	private Window window;

	/** The test thread's work runs at the start of every frame, the game's blocking ones included. */
	@Inject(method = "runTick", at = @At("HEAD"))
	private void diorama$runTestTasks(boolean tick, CallbackInfo ci) {
		ShimThreading.runClientTasks();
	}

	@Inject(method = "runTick", at = @At("RETURN"))
	private void diorama$frameDrawn(boolean tick, CallbackInfo ci) {
		ShimThreading.onFrameEnd();
	}


	// Exit code 1 if a test failed, 2 if the game closed before the tests finished. From 26.2 the
	// game leaves main() instead of calling System.exit, so the shim exits once it has closed.
	@Inject(method = "exitWorldAndClose", at = @At("RETURN"))
	private void diorama$testExitCode(CallbackInfo ci) {
		int code = GameShim.exitCode(0);
		if (code != 0) {
			System.exit(code);
		}
	}
}
