package com.ghostghg.villagertradeanalyzer.client.trade;

import com.ghostghg.villagertradeanalyzer.VillagerTradeAnalyzer;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public final class VillagerTradeComparator {
	private static Map<TradeIdentity, BestOfferSummary> previousBestOffers = Map.of();
	private static Map<TradeIdentity, BestOfferSummary> currentTradeSummaries = Map.of();

	private VillagerTradeComparator() {
	}

	public static void update(
			List<Villager> nearbyVillagers,
			Map<UUID, NearbyVillagerTracker.CapturedVillagerTrades> capturedTradeOffers
	) {
		List<Villager> knownNearbyVillagers = nearbyVillagers.stream()
				.filter(villager -> capturedTradeOffers.containsKey(villager.getUUID()))
				.sorted(Comparator.comparing(villager -> villager.getUUID().toString()))
				.toList();
		Map<TradeIdentity, TradeGroup> tradeGroups = new LinkedHashMap<>();

		for (Villager villager : knownNearbyVillagers) {
			NearbyVillagerTracker.CapturedVillagerTrades villagerTrades =
					capturedTradeOffers.get(villager.getUUID());
			String label = villagerLabel(villager);
			for (TradeOfferSnapshot offer : villagerTrades.offers()) {
				TradeIdentity identity = identity(offer);
				TradeGroup group = tradeGroups.computeIfAbsent(
						identity,
						ignored -> new TradeGroup(describeTrade(offer))
				);
				Candidate candidate = new Candidate(
						villager.getUUID(),
						label,
						offer.priceModifiers().baseInputCount(),
						offer.priceModifiers().currentInputCount()
				);
				group.candidates().merge(
						villager.getUUID(),
						candidate,
						(current, incoming) -> incoming.currentPrice() < current.currentPrice()
								|| incoming.currentPrice() == current.currentPrice()
										&& incoming.basePrice() < current.basePrice()
								? incoming
								: current
				);
			}
		}

		Map<TradeIdentity, BestOfferSummary> currentSummaries = new LinkedHashMap<>();
		Map<TradeIdentity, BestOfferSummary> currentBestOffers = new LinkedHashMap<>();
		for (Map.Entry<TradeIdentity, TradeGroup> entry : tradeGroups.entrySet()) {
			List<Candidate> candidates = entry.getValue().candidates().values().stream()
					.sorted(Comparator.comparingInt(Candidate::currentPrice)
							.thenComparingInt(Candidate::basePrice)
							.thenComparing(Candidate::label)
							.thenComparing(candidate -> candidate.villagerId().toString()))
					.toList();
			BestOfferSummary summary = new BestOfferSummary(entry.getValue().tradeDescription(), candidates);
			currentSummaries.put(entry.getKey(), summary);
			if (candidates.size() >= 2) {
				currentBestOffers.put(entry.getKey(), summary);
			}
		}

		for (Map.Entry<TradeIdentity, BestOfferSummary> entry : currentBestOffers.entrySet()) {
			BestOfferSummary previous = previousBestOffers.get(entry.getKey());
			if (!entry.getValue().equals(previous)) {
				logBestOffer(entry.getValue());
			}
		}
		currentTradeSummaries = Map.copyOf(currentSummaries);
		previousBestOffers = Map.copyOf(currentBestOffers);
	}

	public static ComparisonResult compareWithNearbyVillagers(
			TradeOfferSnapshot offer,
			UUID currentVillagerId
	) {
		BestOfferSummary summary = currentTradeSummaries.get(identity(offer));
		if (summary == null) {
			return new ComparisonResult(0, List.of());
		}

		int currentPrice = offer.priceModifiers().currentInputCount();
		List<Candidate> otherVillagers = summary.candidates().stream()
				.filter(candidate -> !candidate.villagerId().equals(currentVillagerId))
				.toList();
		List<BetterOffer> betterOffers = otherVillagers.stream()
				.filter(candidate -> candidate.currentPrice() < currentPrice)
				.map(candidate -> new BetterOffer(
						candidate.label(),
						candidate.currentPrice(),
						candidate.basePrice(),
						currentPrice - candidate.currentPrice()
				))
				.toList();
		return new ComparisonResult(otherVillagers.size(), betterOffers);
	}

	public static void clear() {
		previousBestOffers = Map.of();
		currentTradeSummaries = Map.of();
	}

	private static TradeIdentity identity(TradeOfferSnapshot offer) {
		List<ItemIdentity> inputs = new ArrayList<>(offer.inputs().size());
		for (int index = 0; index < offer.inputs().size(); index++) {
			TradeItemSnapshot input = offer.inputs().get(index);
			ItemStack stack = input.stack();
			inputs.add(new ItemIdentity(
					input.itemId(),
					stack.getComponents(),
					index == 0 ? 0 : stack.getCount()
			));
		}

		TradeItemSnapshot output = offer.output();
		ItemStack outputStack = output.stack();
		return new TradeIdentity(
				inputs,
				new ItemIdentity(output.itemId(), outputStack.getComponents(), outputStack.getCount())
		);
	}

	private static String describeTrade(TradeOfferSnapshot offer) {
		String inputs = offer.inputs().stream()
				.map(VillagerTradeComparator::describeItem)
				.collect(Collectors.joining(" + "));
		return inputs + " -> " + offer.output().description();
	}

	private static String describeItem(TradeItemSnapshot item) {
		String name = item.stack().getHoverName().getString();
		if (item.storedEnchantments().isEmpty()) {
			return name;
		}
		return name + " [" + item.storedEnchantments().stream()
				.map(StoredEnchantmentSnapshot::description)
				.collect(Collectors.joining(", ")) + "]";
	}

	private static String villagerLabel(Villager villager) {
		String profession = BuiltInRegistries.VILLAGER_PROFESSION
				.getKey(villager.getVillagerData().profession().value())
				.toString();
		String shortId = villager.getUUID().toString().substring(0, 8);
		return villager.getName().getString() + " (" + profession + ", " + shortId + ")";
	}

	private static void logBestOffer(BestOfferSummary summary) {
		int bestPrice = summary.candidates().get(0).currentPrice();
		String winners = summary.candidates().stream()
				.filter(candidate -> candidate.currentPrice() == bestPrice)
				.map(Candidate::label)
				.collect(Collectors.joining(", "));
		String offers = summary.candidates().stream()
				.map(candidate -> {
					int difference = candidate.currentPrice() - bestPrice;
					String relativePrice = difference == 0 ? "BEST" : "+" + difference;
					return relativePrice + " " + candidate.label()
							+ "=current:" + candidate.currentPrice()
							+ ",base:" + candidate.basePrice();
				})
				.collect(Collectors.joining("; "));
		VillagerTradeAnalyzer.LOGGER.info(
				"[TRADE_ANALYZER][BEST_OFFER] trade={} | bestCurrentInput={} | winners={} | offers=[{}]",
				summary.tradeDescription(),
				bestPrice,
				winners,
				offers
		);
	}

	private record ItemIdentity(String itemId, DataComponentMap components, int count) {
	}

	private record TradeIdentity(List<ItemIdentity> inputs, ItemIdentity output) {
		private TradeIdentity {
			inputs = List.copyOf(inputs);
		}
	}

	private static final class TradeGroup {
		private final String tradeDescription;
		private final Map<UUID, Candidate> candidates = new LinkedHashMap<>();

		private TradeGroup(String tradeDescription) {
			this.tradeDescription = tradeDescription;
		}

		private String tradeDescription() {
			return tradeDescription;
		}

		private Map<UUID, Candidate> candidates() {
			return candidates;
		}
	}

	private record Candidate(UUID villagerId, String label, int basePrice, int currentPrice) {
	}

	public record BetterOffer(String villagerLabel, int currentPrice, int basePrice, int cheaperBy) {
	}

	public record ComparisonResult(int otherVillagerCount, List<BetterOffer> betterOffers) {
		public ComparisonResult {
			betterOffers = List.copyOf(betterOffers);
		}
	}

	private record BestOfferSummary(
			String tradeDescription,
			List<Candidate> candidates
	) {
		private BestOfferSummary {
			candidates = List.copyOf(candidates);
		}
	}
}
