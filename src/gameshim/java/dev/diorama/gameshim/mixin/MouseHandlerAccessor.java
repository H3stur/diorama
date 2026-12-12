package dev.diorama.gameshim.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;

/** The window system callbacks the mouse handler registers, for simulated input. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {
	@Invoker("onButton")
	void diorama$onButton(long window, MouseButtonInfo button, int action);

	@Invoker("onScroll")
	void diorama$onScroll(long window, double xOffset, double yOffset);

	@Invoker("onMove")
	void diorama$onMove(long window, double x, double y, double deltaX, double deltaY);
}
