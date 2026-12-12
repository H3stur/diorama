package dev.diorama.compat;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

// NeoForge has no HUD element interface of its own: the HUD draws from GUI layers
// (DioramaNeoForge). This stands in for Fabric API's HudElement, which the renames point at.
public interface HudElement {
	void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker);
}
