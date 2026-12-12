package dev.diorama.mixin;

import dev.diorama.render.GuiStacks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/**
 * What {@link GuiStacks} needs to leave an addon's graphics as it found them: the pose stack,
 * swapped for Diorama's own while it draws.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsMixin implements GuiStacks.Poses {
	@Shadow
	@Final
	@Mutable
	private Matrix3x2fStack pose;

	@Override
	public void diorama$setPose(Matrix3x2fStack pose) {
		this.pose = pose;
	}
}
