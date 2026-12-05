package com.ghostghg.villagertradeanalyzer.client;

import com.ghostghg.villagertradeanalyzer.VillagerTradeAnalyzer;
import com.ghostghg.villagertradeanalyzer.client.trade.NearbyVillagerTracker;
import com.ghostghg.villagertradeanalyzer.client.trade.TradeScreenDetector;
import com.ghostghg.villagertradeanalyzer.client.trade.VanillaTradePriceMatcher;
import net.fabricmc.api.ClientModInitializer;

import java.io.IOException;

public class VillagerTradeAnalyzerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		try {
			VanillaTradePriceMatcher priceMatcher = VanillaTradePriceMatcher.load();
			TradeScreenDetector.register(priceMatcher);
			NearbyVillagerTracker.register(priceMatcher);
			VillagerTradeAnalyzer.LOGGER.info(
					"Loaded {} distinct Wiki trade references.",
					priceMatcher.referenceCount()
			);
		} catch (IOException exception) {
			VillagerTradeAnalyzer.LOGGER.error("Could not load the Wiki villager trade references.", exception);
			throw new IllegalStateException("Villager trade reference data could not be loaded.", exception);
		}
	}
}
