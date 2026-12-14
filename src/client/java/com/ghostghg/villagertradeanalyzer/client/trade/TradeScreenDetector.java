package com.ghostghg.villagertradeanalyzer.client.trade;

import com.ghostghg.villagertradeanalyzer.VillagerTradeAnalyzer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;

public final class TradeScreenDetector {
	private static Screen activeTradeScreen;

	private TradeScreenDetector() {
	}

	public static void register(VanillaTradePriceMatcher priceMatcher) {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof MerchantScreen) || screen == activeTradeScreen) {
				return;
			}

			activeTradeScreen = screen;
			VillagerTradeAnalyzer.LOGGER.info("Villager trade screen opened.");
			TradeOfferReader.register(
					client,
					screen,
					priceMatcher,
					NearbyVillagerTracker.consumeInteractedVillager(client)
			);
			MerchantAnalysisOverlay.register(screen);
			ScreenEvents.remove(screen).register(removedScreen -> {
				if (activeTradeScreen == removedScreen) {
					activeTradeScreen = null;
					TradeOfferReader.clear();
					VillagerTradeAnalyzer.LOGGER.info("Villager trade screen closed.");
				}
			});
		});
	}
}
