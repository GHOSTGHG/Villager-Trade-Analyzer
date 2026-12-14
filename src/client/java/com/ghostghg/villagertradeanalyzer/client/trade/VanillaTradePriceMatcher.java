package com.ghostghg.villagertradeanalyzer.client.trade;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class VanillaTradePriceMatcher {
	private static final String RESOURCE_PATH =
			"/assets/villager-trade-analyzer/vanilla-trade-prices.json";
	private static final List<String> COLORS = List.of(
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
			"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
	);
	private static final Map<String, String> ITEM_ID_ALIASES = Map.ofEntries(
			Map.entry("Block of Quartz", "quartz_block"),
			Map.entry("Book and Quill", "writable_book"),
			Map.entry("Bottle o' Enchanting", "experience_bottle"),
			Map.entry("Bucket of Cod", "cod_bucket"),
			Map.entry("Buried Trial Chambers Map", "filled_map"),
			Map.entry("Empty Map", "map"),
			Map.entry("Leather Cap", "leather_helmet"),
			Map.entry("Leather Pants", "leather_leggings"),
			Map.entry("Leather Tunic", "leather_chestplate"),
			Map.entry("Nether Quartz", "quartz"),
			Map.entry("Ocean Monument Map", "filled_map"),
			Map.entry("Pufferfish (item)", "pufferfish"),
			Map.entry("Rabbit's Foot", "rabbit_foot"),
			Map.entry("Raw Beef", "beef"),
			Map.entry("Raw Chicken", "chicken"),
			Map.entry("Raw Cod", "cod"),
			Map.entry("Raw Mutton", "mutton"),
			Map.entry("Raw Porkchop", "porkchop"),
			Map.entry("Raw Rabbit", "rabbit"),
			Map.entry("Raw Salmon", "salmon"),
			Map.entry("Tropical Fish (item)", "tropical_fish"),
			Map.entry("Village Map", "filled_map"),
			Map.entry("Woodland Mansion Map", "filled_map")
	);

	private final List<TradeReference> references;

	private VanillaTradePriceMatcher(List<TradeReference> references) {
		this.references = List.copyOf(references);
	}

	public static VanillaTradePriceMatcher load() throws IOException {
		try (InputStream stream = VanillaTradePriceMatcher.class.getResourceAsStream(RESOURCE_PATH)) {
			if (stream == null) {
				throw new IOException("Missing Wiki trade price resource: " + RESOURCE_PATH);
			}

			CatalogData catalog;
			try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
				catalog = new Gson().fromJson(reader, CatalogData.class);
			} catch (JsonParseException exception) {
				throw new IOException("Invalid Wiki trade price resource: " + RESOURCE_PATH, exception);
			}

			if (catalog == null || catalog.trades == null || catalog.trades.isEmpty()) {
				throw new IOException("Wiki trade price resource has no trade entries: " + RESOURCE_PATH);
			}

			List<TradeReference> references = new ArrayList<>(catalog.trades.size());
			for (int index = 0; index < catalog.trades.size(); index++) {
				references.add(toReference(catalog.trades.get(index), index));
			}
			return new VanillaTradePriceMatcher(collapseEquivalentReferences(references));
		}
	}

	public MatchResult match(TradeOfferSnapshot offer) {
		List<TradeReference> matches = references.stream()
				.filter(reference -> reference.matches(offer))
				.toList();
		Optional<PriceRange> enchantedBookPriceRange = enchantedBookPriceRange(offer, matches);
		Optional<PriceComparison> priceComparison = matches.size() == 1
				? Optional.of(comparePrices(offer, matches.get(0), enchantedBookPriceRange))
				: Optional.empty();
		return new MatchResult(matches, enchantedBookPriceRange, priceComparison);
	}

	public int referenceCount() {
		return references.size();
	}

	private static TradeReference toReference(TradeData trade, int index) throws IOException {
		if (trade == null || isBlank(trade.profession) || isBlank(trade.level)
				|| trade.inputs == null || trade.inputs.isEmpty() || trade.output == null) {
			throw invalidTrade(index, "missing profession, level, input, or output");
		}

		List<ReferenceItem> inputs = new ArrayList<>(trade.inputs.size());
		for (ItemData input : trade.inputs) {
			inputs.add(toReferenceItem(input, index));
		}
		ReferenceItem output = toReferenceItem(trade.output, index);
		return new TradeReference(List.of(trade.profession), List.of(trade.level), trade.priceMultiplier, inputs, output);
	}

	private static List<TradeReference> collapseEquivalentReferences(List<TradeReference> references) {
		Map<ReferenceIdentity, TradeReference> representatives = new LinkedHashMap<>();
		Map<ReferenceIdentity, LinkedHashSet<String>> professionsByIdentity = new LinkedHashMap<>();
		Map<ReferenceIdentity, LinkedHashSet<String>> levelsByIdentity = new LinkedHashMap<>();
		for (TradeReference reference : references) {
			ReferenceIdentity identity = new ReferenceIdentity(
					reference.priceMultiplier(),
					reference.inputs(),
					reference.output()
			);
			representatives.putIfAbsent(identity, reference);
			professionsByIdentity.computeIfAbsent(identity, ignored -> new LinkedHashSet<>())
					.addAll(reference.professions());
			levelsByIdentity.computeIfAbsent(identity, ignored -> new LinkedHashSet<>())
					.addAll(reference.levels());
		}

		List<TradeReference> collapsed = new ArrayList<>(representatives.size());
		for (Map.Entry<ReferenceIdentity, TradeReference> entry : representatives.entrySet()) {
			TradeReference reference = entry.getValue();
			collapsed.add(new TradeReference(
					List.copyOf(professionsByIdentity.get(entry.getKey())),
					List.copyOf(levelsByIdentity.get(entry.getKey())),
					reference.priceMultiplier(),
					reference.inputs(),
					reference.output()
			));
		}
		return collapsed;
	}

	private static ReferenceItem toReferenceItem(ItemData item, int tradeIndex) throws IOException {
		if (item == null || isBlank(item.wikiItem) || item.quantity == null
				|| item.quantity.min < 1 || item.quantity.max < item.quantity.min) {
			throw invalidTrade(tradeIndex, "invalid item or quantity range");
		}
		return new ReferenceItem(item.wikiItem, item.quantity.min, item.quantity.max,
				itemIdsForWikiName(item.wikiItem));
	}

	private static IOException invalidTrade(int index, String reason) {
		return new IOException("Invalid Wiki trade entry at index " + index + ": " + reason);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static Set<String> itemIdsForWikiName(String wikiItem) {
		if (wikiItem.equals("Boat")) {
			return Set.of(
					"minecraft:oak_boat", "minecraft:spruce_boat", "minecraft:birch_boat",
					"minecraft:jungle_boat", "minecraft:acacia_boat", "minecraft:dark_oak_boat",
					"minecraft:mangrove_boat", "minecraft:cherry_boat", "minecraft:bamboo_raft"
			);
		}
		if (wikiItem.startsWith("Any color ")) {
			String variant = wikiItem.substring("Any color ".length());
			if (variant.equals("Banner")) {
				return coloredItemIds("banner");
			}
			if (variant.equals("Bed")) {
				return coloredItemIds("bed");
			}
			if (variant.equals("Carpet")) {
				return coloredItemIds("carpet");
			}
			if (variant.equals("Glazed Terracotta")) {
				return coloredItemIds("glazed_terracotta");
			}
			if (variant.equals("Stained Terracotta")) {
				return coloredItemIds("terracotta");
			}
			if (variant.equals("Wool")) {
				return coloredItemIds("wool");
			}
			return Set.of();
		}
		if (wikiItem.equals("Banner")) {
			return coloredItemIds("banner");
		}

		String itemId = ITEM_ID_ALIASES.get(wikiItem);
		if (itemId == null && wikiItem.startsWith("Enchanted ") && !wikiItem.equals("Enchanted Book")) {
			itemId = normalizeItemName(wikiItem.substring("Enchanted ".length()));
		}
		if (itemId == null) {
			itemId = normalizeItemName(wikiItem);
		}
		return Set.of("minecraft:" + itemId);
	}

	private static Set<String> coloredItemIds(String suffix) {
		Set<String> itemIds = new HashSet<>();
		for (String color : COLORS) {
			itemIds.add("minecraft:" + color + "_" + suffix);
		}
		return Set.copyOf(itemIds);
	}

	private static String normalizeItemName(String wikiItem) {
		return wikiItem.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "_")
				.replaceAll("^_|_$", "");
	}

	private static Optional<PriceRange> enchantedBookPriceRange(
			TradeOfferSnapshot offer,
			List<TradeReference> matches
	) {
		if (matches.isEmpty() || !offer.output().itemId().equals("minecraft:enchanted_book")
				|| offer.output().storedEnchantments().size() != 1) {
			return Optional.empty();
		}

		StoredEnchantmentSnapshot enchantment = offer.output().storedEnchantments().get(0);
		if (enchantment.level() < 1) {
			return Optional.empty();
		}

		long multiplier = enchantment.doublesTradePrice() ? 2 : 1;
		int minimum = (int) Math.min(64, multiplier * (2L + 3L * enchantment.level()));
		int maximum = (int) Math.min(64, multiplier * (6L + 13L * enchantment.level()));
		return Optional.of(new PriceRange(minimum, maximum));
	}

	private static PriceComparison comparePrices(
			TradeOfferSnapshot offer,
			TradeReference reference,
			Optional<PriceRange> enchantedBookPriceRange
	) {
		boolean[] matchedInputs = new boolean[reference.inputs().size()];
		List<InputPriceComparison> comparisons = new ArrayList<>(offer.inputs().size());

		for (TradeItemSnapshot currentInput : offer.inputs()) {
			String currentItemId = currentInput.itemId();
			int referenceIndex = -1;
			for (int index = 0; index < reference.inputs().size(); index++) {
				if (!matchedInputs[index] && reference.inputs().get(index).matches(currentItemId)) {
					referenceIndex = index;
					matchedInputs[index] = true;
					break;
				}
			}
			if (referenceIndex < 0) {
				throw new IllegalStateException("Matched trade inputs no longer match their Wiki reference.");
			}

			ReferenceItem referenceInput = reference.inputs().get(referenceIndex);
			PriceRange referenceRange = currentItemId.equals("minecraft:emerald")
					? enchantedBookPriceRange.orElseGet(
							() -> new PriceRange(referenceInput.minimum(), referenceInput.maximum())
					)
					: new PriceRange(referenceInput.minimum(), referenceInput.maximum());
			int currentCount = currentInput.stack().getCount();
			PriceRelation relation = currentCount < referenceRange.minimum()
					? PriceRelation.BELOW_REFERENCE
					: currentCount > referenceRange.maximum()
							? PriceRelation.ABOVE_REFERENCE
							: PriceRelation.WITHIN_REFERENCE;
			comparisons.add(new InputPriceComparison(
					referenceInput.wikiItem(),
					currentInput.stack().getHoverName().getString(),
					currentCount,
					referenceRange,
					relation
			));
		}
		return new PriceComparison(comparisons);
	}

	public enum Status {
		MATCHED,
		AMBIGUOUS,
		UNMATCHED
	}

	public record MatchResult(
			List<TradeReference> candidates,
			Optional<PriceRange> enchantedBookPriceRange,
			Optional<PriceComparison> priceComparison
	) {
		public MatchResult {
			candidates = List.copyOf(candidates);
		}

		public Status status() {
			if (candidates.isEmpty()) {
				return Status.UNMATCHED;
			}
			return candidates.size() == 1 ? Status.MATCHED : Status.AMBIGUOUS;
		}
	}

	public record PriceRange(int minimum, int maximum) {
		public String description() {
			return minimum == maximum ? Integer.toString(minimum) : minimum + "-" + maximum;
		}
	}

	public record PriceComparison(List<InputPriceComparison> inputs) {
		public PriceComparison {
			inputs = List.copyOf(inputs);
		}
	}

	public record InputPriceComparison(
			String wikiItem,
			String currentItem,
			int currentCount,
			PriceRange referenceRange,
			PriceRelation relation
	) {
		public String description() {
			String comparison = switch (relation) {
				case BELOW_REFERENCE -> (referenceRange.minimum() - currentCount)
						+ " cheaper than Wiki minimum";
				case WITHIN_REFERENCE -> referenceRange.minimum() == referenceRange.maximum()
						? "matches Wiki price"
						: "within Wiki price range";
				case ABOVE_REFERENCE -> (currentCount - referenceRange.maximum())
						+ " more expensive than Wiki maximum";
			};
			return "Current: " + currentCount + "x " + currentItem + ", Wiki: "
					+ referenceRange.description() + "x " + wikiItem + " - " + comparison;
		}
	}

	public enum PriceRelation {
		BELOW_REFERENCE,
		WITHIN_REFERENCE,
		ABOVE_REFERENCE
	}

	public record TradeReference(
			List<String> professions,
			List<String> levels,
			double priceMultiplier,
			List<ReferenceItem> inputs,
			ReferenceItem output
	) {
		public TradeReference {
			professions = List.copyOf(professions);
			levels = List.copyOf(levels);
			inputs = List.copyOf(inputs);
		}

		private boolean matches(TradeOfferSnapshot offer) {
			if (!output.matches(offer.output().itemId(), offer.output().stack().getCount())
					|| inputs.size() != offer.inputs().size()
					|| Float.compare(
							offer.priceModifiers().priceMultiplier(),
							(float) priceMultiplier
					) != 0) {
				return false;
			}

			boolean[] matchedInputs = new boolean[inputs.size()];
			for (int offerIndex = 0; offerIndex < offer.inputs().size(); offerIndex++) {
				TradeItemSnapshot offerInput = offer.inputs().get(offerIndex);
				int offerInputCount = offerIndex == 0
						? offer.priceModifiers().baseInputCount()
						: offerInput.stack().getCount();
				boolean found = false;
				for (int index = 0; index < inputs.size(); index++) {
					if (!matchedInputs[index]
							&& inputs.get(index).matches(offerInput.itemId(), offerInputCount)) {
						matchedInputs[index] = true;
						found = true;
						break;
					}
				}
				if (!found) {
					return false;
				}
			}
			return true;
		}

		public String description() {
			String inputDescription = inputs.stream()
					.map(ReferenceItem::description)
					.reduce((left, right) -> left + " + " + right)
					.orElse("");
			String levelDescription = levels.size() == 1
					? " " + levels.get(0)
					: " [" + String.join(", ", levels) + "]";
			return String.join(", ", professions) + levelDescription + ": "
					+ inputDescription + " -> " + output.description()
					+ " (price multiplier " + priceMultiplier + ")";
		}
	}

	private record ReferenceIdentity(
			double priceMultiplier,
			List<ReferenceItem> inputs,
			ReferenceItem output
	) {
	}

	public record ReferenceItem(String wikiItem, int minimum, int maximum, Set<String> itemIds) {
		public ReferenceItem {
			itemIds = Set.copyOf(itemIds);
		}

		private boolean matches(String itemId) {
			return itemIds.contains(itemId);
		}

		private boolean matches(String itemId, int count) {
			return matches(itemId) && minimum <= count && count <= maximum;
		}

		public String description() {
			String quantity = minimum == maximum ? Integer.toString(minimum) : minimum + "-" + maximum;
			return quantity + "x " + wikiItem;
		}
	}

	private static final class CatalogData {
		private List<TradeData> trades;
	}

	private static final class TradeData {
		private String profession;
		private String level;
		private double priceMultiplier;
		private List<ItemData> inputs;
		private ItemData output;
	}

	private static final class ItemData {
		private String wikiItem;
		private QuantityData quantity;
	}

	private static final class QuantityData {
		private int min;
		private int max;
	}
}
