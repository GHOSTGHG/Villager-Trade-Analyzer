package com.ghostghg.villagertradeanalyzer.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("leftPos")
	int villagerTradeAnalyzer$getLeftPos();

	@Accessor("topPos")
	int villagerTradeAnalyzer$getTopPos();
}
