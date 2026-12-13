package com.ghostghg.villagertradeanalyzer.client.trade;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public record TradeOfferSnapshot(
		List<TradeItemSnapshot> inputs,
		TradeItemSnapshot output,
		VanillaTradePriceMatcher.MatchResult referenceMatch,
		TradePriceModifierSnapshot priceModifiers
) {
	public TradeOfferSnapshot {
		inputs = List.copyOf(inputs);
	}

	public static TradeOfferSnapshot from(
			MerchantOffer offer,
			Player player,
			VanillaTradePriceMatcher priceMatcher
	) {
		return from(offer, priceMatcher, TradePriceModifierSnapshot.capture(offer, player));
	}

	static TradeOfferSnapshot from(
			MerchantOffer offer,
			VanillaTradePriceMatcher priceMatcher,
			TradePriceModifierSnapshot priceModifiers
	) {
		List<TradeItemSnapshot> inputs = new ArrayList<>(2);
		ItemStack firstInput = offer.getCostA();
		if (!firstInput.isEmpty()) {
			firstInput.setCount(priceModifiers.currentInputCount());
		}
		addIfNotEmpty(inputs, firstInput);
		addIfNotEmpty(inputs, offer.getCostB());
		TradeOfferSnapshot snapshot = new TradeOfferSnapshot(
				inputs,
				new TradeItemSnapshot(offer.getResult()),
				new VanillaTradePriceMatcher.MatchResult(List.of(), Optional.empty(), Optional.empty()),
				priceModifiers
		);
		return new TradeOfferSnapshot(
				inputs,
				snapshot.output(),
				priceMatcher.match(snapshot),
				snapshot.priceModifiers()
		);
	}

	public String description() {
		String inputDescription = inputs.stream()
				.map(TradeItemSnapshot::description)
				.collect(Collectors.joining(" + "));
		return inputDescription + " -> " + output.description();
	}

	public Optional<OriginalPriceRating> originalPriceRating() {
		return referenceMatch.priceComparison().flatMap(comparison -> {
			if (comparison.inputs().isEmpty()) {
				return Optional.empty();
			}

			VanillaTradePriceMatcher.PriceRange wikiRange = comparison.inputs().get(0).referenceRange();
			int basePrice = priceModifiers.baseInputCount();
			PriceRating rating = PriceRating.forPrice(basePrice, wikiRange);
			return Optional.of(new OriginalPriceRating(rating, basePrice, wikiRange));
		});
	}

	private static void addIfNotEmpty(List<TradeItemSnapshot> inputs, ItemStack stack) {
		if (!stack.isEmpty()) {
			inputs.add(new TradeItemSnapshot(stack));
		}
	}

	public record OriginalPriceRating(
			PriceRating rating,
			int basePrice,
			VanillaTradePriceMatcher.PriceRange wikiRange
	) {
	}

	public enum PriceRating {
		BAD("bad"),
		NORMAL("normal"),
		GOOD("good"),
		PERFECT("perfect");

		public static PriceRating forPrice(int price, VanillaTradePriceMatcher.PriceRange range) {
			if (range.minimum() == range.maximum()) {
				return NORMAL;
			}
			if (price == range.minimum()) {
				return PERFECT;
			}

			int rangeWidth = range.maximum() - range.minimum();
			int normalMinimum = (int) Math.round(range.minimum() + rangeWidth * 0.4);
			int normalMaximum = (int) Math.round(range.minimum() + rangeWidth * 0.6);
			if (price < normalMinimum) {
				return GOOD;
			}
			if (price > normalMaximum) {
				return BAD;
			}
			return NORMAL;
		}

		private final String description;

		PriceRating(String description) {
			this.description = description;
		}

		public String description() {
			return description;
		}
	}
}
