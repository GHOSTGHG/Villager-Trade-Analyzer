package com.ghostghg.villagertradeanalyzer.client.trade;

import com.ghostghg.villagertradeanalyzer.VillagerTradeAnalyzer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.MerchantMenu;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public final class TradeOfferReader {
	private static List<TradeOfferSnapshot> currentOffers = List.of();
	private static Optional<NearbyVillagerTracker.InteractedVillager> currentVillager = Optional.empty();

	private TradeOfferReader() {
	}

	public static void register(
			Minecraft client,
			Screen screen,
			VanillaTradePriceMatcher priceMatcher,
			Optional<NearbyVillagerTracker.InteractedVillager> interactedVillager
	) {
		currentOffers = List.of();
		currentVillager = interactedVillager;
		ScreenEvents.afterTick(screen).register(new PendingOfferRead(client, priceMatcher, interactedVillager));
	}

	public static List<TradeOfferSnapshot> getCurrentOffers() {
		return currentOffers;
	}

	public static Optional<NearbyVillagerTracker.InteractedVillager> getCurrentVillager() {
		return currentVillager;
	}

	static void clear() {
		currentOffers = List.of();
		currentVillager = Optional.empty();
	}

	private static List<TradeOfferSnapshot> readOffers(
			MerchantMenu menu,
			Player player,
			VanillaTradePriceMatcher priceMatcher
	) {
		return menu.getOffers().stream()
				.map(offer -> TradeOfferSnapshot.from(offer, player, priceMatcher))
				.toList();
	}

	private static final class PendingOfferRead implements ScreenEvents.AfterTick {
		private final Minecraft client;
		private final VanillaTradePriceMatcher priceMatcher;
		private final Optional<NearbyVillagerTracker.InteractedVillager> interactedVillager;
		private boolean offersRead;

		private PendingOfferRead(
				Minecraft client,
				VanillaTradePriceMatcher priceMatcher,
				Optional<NearbyVillagerTracker.InteractedVillager> interactedVillager
		) {
			this.client = client;
			this.priceMatcher = priceMatcher;
			this.interactedVillager = interactedVillager;
		}

		@Override
		public void afterTick(Screen screen) {
			if (client.player == null || client.level == null
					|| !(client.player.containerMenu instanceof MerchantMenu menu)) {
				return;
			}

			List<TradeOfferSnapshot> offers = readOffers(menu, client.player, priceMatcher);
			if (offers.isEmpty()) {
				return;
			}

			if (!offersRead) {
				offersRead = true;
				VillagerTradeAnalyzer.LOGGER.info("Read {} villager trade offers.", offers.size());
				if (interactedVillager.isPresent()) {
					NearbyVillagerTracker.InteractedVillager villager = interactedVillager.orElseThrow();
					VillagerTradeAnalyzer.LOGGER.info(
							"Capturing offers for villager {} ({}).",
							villager.name(),
							villager.id()
					);
				} else {
					VillagerTradeAnalyzer.LOGGER.info(
							"These offers could not be associated with a Villager. Interact directly with a Villager to include its trades in comparisons."
					);
				}
				for (int index = 0; index < offers.size(); index++) {
					logOffer(index + 1, offers.get(index));
				}
			} else {
				logOfferChanges(offers);
			}
			currentOffers = List.copyOf(offers);
			interactedVillager.ifPresent(villager ->
					NearbyVillagerTracker.captureTradeOffers(
							villager,
							currentOffers,
							menu.getOffers(),
							client.level
					)
			);
		}

		private void logOfferChanges(List<TradeOfferSnapshot> offers) {
			boolean[] matchedPreviousOffers = new boolean[currentOffers.size()];
			for (int index = 0; index < offers.size(); index++) {
				TradeOfferSnapshot offer = offers.get(index);
				int previousIndex = findPreviousOffer(offer, matchedPreviousOffers);
				if (previousIndex < 0) {
					VillagerTradeAnalyzer.LOGGER.info("New trade added at position {}: {}", index + 1, offer.description());
					logOffer(index + 1, offer);
				} else {
					matchedPreviousOffers[previousIndex] = true;
					TradeOfferSnapshot previousOffer = currentOffers.get(previousIndex);
					if (previousOffer.priceModifiers().currentInputCount()
							!= offer.priceModifiers().currentInputCount()) {
						VillagerTradeAnalyzer.LOGGER.info(
								"Trade {} input price changed: {} -> {}.",
								index + 1,
								previousOffer.inputs().get(0).description(),
								offer.inputs().get(0).description()
						);
						logOffer(index + 1, offer);
					}
				}
			}
		}

		private int findPreviousOffer(TradeOfferSnapshot offer, boolean[] matchedPreviousOffers) {
			for (int index = 0; index < currentOffers.size(); index++) {
				if (!matchedPreviousOffers[index] && hasSameTradeIdentity(currentOffers.get(index), offer)) {
					return index;
				}
			}
			return -1;
		}

		private static boolean hasSameTradeIdentity(
				TradeOfferSnapshot previousOffer,
				TradeOfferSnapshot currentOffer
		) {
			if (previousOffer.inputs().size() != currentOffer.inputs().size()) {
				return false;
			}
			for (int index = 0; index < previousOffer.inputs().size(); index++) {
				ItemStack previousStack = previousOffer.inputs().get(index).stack();
				ItemStack currentStack = currentOffer.inputs().get(index).stack();
				if (!ItemStack.isSameItemSameComponents(previousStack, currentStack)) {
					return false;
				}
				int previousCount = index == 0
						? previousOffer.priceModifiers().baseInputCount()
						: previousStack.getCount();
				int currentCount = index == 0
						? currentOffer.priceModifiers().baseInputCount()
						: currentStack.getCount();
				if (previousCount != currentCount) {
					return false;
				}
			}

			ItemStack previousOutput = previousOffer.output().stack();
			ItemStack currentOutput = currentOffer.output().stack();
			return ItemStack.isSameItemSameComponents(previousOutput, currentOutput)
					&& previousOutput.getCount() == currentOutput.getCount();
		}

		private static void logOffer(int tradeNumber, TradeOfferSnapshot offer) {
			VillagerTradeAnalyzer.LOGGER.info("Trade {}: {}", tradeNumber, offer.description());
			logPriceModifiers(tradeNumber, offer.priceModifiers());
			switch (offer.referenceMatch().status()) {
				case MATCHED -> VillagerTradeAnalyzer.LOGGER.info(
						"Trade {} Wiki reference: {}",
						tradeNumber,
						offer.referenceMatch().candidates().get(0).description()
				);
				case AMBIGUOUS -> {
					VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} has {} possible Wiki references; no reference was assigned.",
							tradeNumber,
							offer.referenceMatch().candidates().size()
					);
					for (VanillaTradePriceMatcher.TradeReference candidate
							: offer.referenceMatch().candidates()) {
						VillagerTradeAnalyzer.LOGGER.info("Trade {} candidate: {}", tradeNumber, candidate.description());
					}
				}
				case UNMATCHED -> VillagerTradeAnalyzer.LOGGER.info(
						"Trade {} has no matching Wiki reference.",
						tradeNumber
				);
			}
			if (offer.referenceMatch().priceComparison().isPresent()) {
				for (VanillaTradePriceMatcher.InputPriceComparison comparison
						: offer.referenceMatch().priceComparison().orElseThrow().inputs()) {
					VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} price comparison: {}",
							tradeNumber,
							comparison.description()
					);
				}
			}
			var originalPriceRating = offer.originalPriceRating();
			if (originalPriceRating.isPresent()) {
				TradeOfferSnapshot.OriginalPriceRating rating = originalPriceRating.orElseThrow();
				VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} original-price rating: {} (base input: {}, Wiki range: {}).",
							tradeNumber,
							rating.rating().description(),
							rating.basePrice(),
							rating.wikiRange().description()
				);
			} else {
				VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} has no original-price rating because no unique Wiki reference is available.",
							tradeNumber
				);
			}
			if (offer.output().itemId().equals("minecraft:enchanted_book")) {
				var refinedPriceRange = offer.referenceMatch().enchantedBookPriceRange();
				if (refinedPriceRange.isPresent()) {
					VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} enchantment-specific Wiki price range: {} emeralds before discounts.",
							tradeNumber,
							refinedPriceRange.orElseThrow().description()
					);
				} else {
					VillagerTradeAnalyzer.LOGGER.info(
							"Trade {} has no single known enchantment level for price refinement.",
							tradeNumber
					);
				}
			}
		}

		private static void logPriceModifiers(int tradeNumber, TradePriceModifierSnapshot modifiers) {
			VillagerTradeAnalyzer.LOGGER.info(
					"Trade {} price modifiers: base {} -> current {} ({}); demand={}, multiplier={}, demand adjustment=+{}, special price adjustment={}.",
					tradeNumber,
					modifiers.baseInputCount(),
					modifiers.currentInputCount(),
					modifiers.netPriceDescription(),
					modifiers.demand(),
					modifiers.priceMultiplier(),
					modifiers.demandPriceAdjustment(),
					modifiers.specialPriceAdjustment()
			);

			if (modifiers.demandPriceAdjustment() > 0) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Trade {} demand adds {} to the base price; it is recalculated at the next successful restock (estimate: up to twice per Minecraft day if the villager can work).",
						tradeNumber,
						modifiers.demandPriceAdjustment()
				);
			}

			modifiers.heroEffect().ifPresent(effect -> VillagerTradeAnalyzer.LOGGER.info(
					"Trade {} Hero of the Village effect: level {}, {} remaining (effect timer). Its contribution is combined with other special price changes.",
					tradeNumber,
					effect.level(),
					effect.remainingTime()
			));

			int specialAdjustment = modifiers.specialPriceAdjustment();
			if (specialAdjustment < 0) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Trade {} has a {} special-price discount, which may combine reputation/gossip and Hero of the Village. Estimated gossip update: within 20 in-game minutes; exact remaining duration is unknown and cure-based gossip can be permanent.",
						tradeNumber,
						-specialAdjustment
				);
			} else if (specialAdjustment > 0) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Trade {} has a {} special-price increase, likely from negative reputation/gossip. Estimated next gossip change: within 20 in-game minutes; exact remaining duration is unknown.",
						tradeNumber,
						specialAdjustment
				);
			}
		}
	}
}
