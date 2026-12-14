package com.ghostghg.villagertradeanalyzer.client.trade;

import com.ghostghg.villagertradeanalyzer.VillagerTradeAnalyzer;
import com.google.gson.JsonElement;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class NearbyVillagerTracker {
	private static final double RADIUS = 16.0;
	private static final double RADIUS_SQUARED = RADIUS * RADIUS;
	private static final int SCAN_INTERVAL_TICKS = 20;
	private static final int INTERACTION_TIMEOUT_TICKS = 100;

	private static List<Villager> nearbyVillagers = List.of();
	private static Map<UUID, VillagerSnapshot> knownVillagers = Map.of();
	private static final Map<UUID, CapturedVillagerTrades> capturedTradeOffers = new HashMap<>();
	private static VanillaTradePriceMatcher priceMatcher;
	private static ClientLevel trackedLevel;
	private static Path tradeCachePath;
	private static boolean tradeCacheWritable;
	private static int ticksUntilScan;
	private static InteractedVillager pendingInteraction;
	private static ClientLevel pendingInteractionLevel;
	private static long pendingInteractionTick;

	private NearbyVillagerTracker() {
	}

	public static void register(VanillaTradePriceMatcher matcher) {
		priceMatcher = matcher;
		ClientTickEvents.END_CLIENT_TICK.register(NearbyVillagerTracker::tick);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (world instanceof ClientLevel level) {
				if (entity instanceof Villager villager && !villager.isBaby()) {
					pendingInteraction = new InteractedVillager(
							villager.getUUID(),
							villager.getName().getString()
					);
					pendingInteractionLevel = level;
					pendingInteractionTick = level.getGameTime();
				} else {
					clearPendingInteraction();
				}
			}
			return InteractionResult.PASS;
		});
	}

	public static List<Villager> getNearbyVillagers() {
		return nearbyVillagers;
	}

	public static Map<UUID, CapturedVillagerTrades> getCapturedTradeOffers() {
		return Map.copyOf(capturedTradeOffers);
	}

	public static Optional<InteractedVillager> consumeInteractedVillager(Minecraft client) {
		InteractedVillager interaction = pendingInteraction;
		boolean isRecentInteraction = interaction != null
				&& client.level != null
				&& pendingInteractionLevel == client.level
				&& client.level.getGameTime() - pendingInteractionTick <= INTERACTION_TIMEOUT_TICKS;
		clearPendingInteraction();
		return isRecentInteraction ? Optional.of(interaction) : Optional.empty();
	}

	public static void captureTradeOffers(
			InteractedVillager villager,
			List<TradeOfferSnapshot> offers,
			MerchantOffers merchantOffers,
			ClientLevel level
	) {
		CapturedVillagerTrades previous = capturedTradeOffers.get(villager.id());
		boolean changed = previous == null || !hasSamePersistentOfferData(previous.offers(), offers);
		boolean needsSave = changed || previous == null || !previous.priceModifiersPersisted();
		JsonElement encodedOffers = previous == null ? null : previous.encodedOffers();
		if (changed && tradeCacheWritable) {
			try {
				encodedOffers = VillagerTradeStorage.encodeOffers(merchantOffers, level);
			} catch (IllegalStateException exception) {
				tradeCacheWritable = false;
				VillagerTradeAnalyzer.LOGGER.error(
						"Could not encode offers for villager {} for persistent storage.",
						villager.id(),
						exception
				);
			}
		}

		capturedTradeOffers.put(
				villager.id(),
				new CapturedVillagerTrades(villager.id(), villager.name(), offers, encodedOffers, true)
		);
		if (needsSave && tradeCacheWritable && encodedOffers != null) {
			saveTradeCache();
		}
		VillagerTradeComparator.update(nearbyVillagers, capturedTradeOffers);
	}

	private static void tick(Minecraft client) {
		if (client.player == null || client.level == null) {
			clear();
			return;
		}

		if (trackedLevel != client.level) {
			trackedLevel = client.level;
			nearbyVillagers = List.of();
			knownVillagers = Map.of();
			capturedTradeOffers.clear();
			clearPendingInteraction();
			ticksUntilScan = SCAN_INTERVAL_TICKS;
			VillagerTradeComparator.clear();
			loadTradeCache(client);
		}

		if (--ticksUntilScan > 0) {
			return;
		}
		ticksUntilScan = SCAN_INTERVAL_TICKS;

		List<Villager> foundVillagers = new ArrayList<>(client.level.getEntitiesOfClass(
				Villager.class,
				client.player.getBoundingBox().inflate(RADIUS),
				villager -> villager.isAlive()
						&& !villager.isBaby()
						&& villager.distanceToSqr(client.player) <= RADIUS_SQUARED
		));
		foundVillagers.sort(Comparator.comparingDouble(villager -> villager.distanceToSqr(client.player)));

		Map<UUID, VillagerSnapshot> currentVillagers = new HashMap<>();
		for (Villager villager : foundVillagers) {
			VillagerSnapshot snapshot = snapshot(villager);
			currentVillagers.put(villager.getUUID(), snapshot);

			VillagerSnapshot previous = knownVillagers.get(villager.getUUID());
			if (previous == null) {
				logDetection(villager, snapshot, client);
			} else if (!previous.profession().equals(snapshot.profession())) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Nearby villager {} changed profession from {} to {}.",
						snapshot.name(),
						previous.profession(),
						snapshot.profession()
				);
			}
		}

		for (Map.Entry<UUID, VillagerSnapshot> entry : knownVillagers.entrySet()) {
			if (!currentVillagers.containsKey(entry.getKey())) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Villager {} ({}) is no longer detected nearby.",
						entry.getValue().name(),
						entry.getValue().profession()
				);
			}
		}

		nearbyVillagers = List.copyOf(foundVillagers);
		knownVillagers = Map.copyOf(currentVillagers);
		VillagerTradeComparator.update(nearbyVillagers, capturedTradeOffers);
	}

	private static VillagerSnapshot snapshot(Villager villager) {
		String profession = BuiltInRegistries.VILLAGER_PROFESSION
				.getKey(villager.getVillagerData().profession().value())
				.toString();
		return new VillagerSnapshot(villager.getName().getString(), profession);
	}

	private static void logDetection(Villager villager, VillagerSnapshot snapshot, Minecraft client) {
		double distance = Math.round(villager.distanceTo(client.player) * 10.0) / 10.0;
		VillagerTradeAnalyzer.LOGGER.info(
				"Nearby villager detected: {} (profession: {}, distance: {} blocks).",
				snapshot.name(),
				snapshot.profession(),
				distance
		);
	}

	private static void clear() {
		nearbyVillagers = List.of();
		knownVillagers = Map.of();
		capturedTradeOffers.clear();
		trackedLevel = null;
		tradeCachePath = null;
		tradeCacheWritable = false;
		ticksUntilScan = 0;
		clearPendingInteraction();
		VillagerTradeComparator.clear();
	}

	private static void loadTradeCache(Minecraft client) {
		tradeCachePath = VillagerTradeStorage.resolveCachePath(client).orElse(null);
		tradeCacheWritable = tradeCachePath != null;
		if (tradeCachePath == null) {
			VillagerTradeAnalyzer.LOGGER.warn(
					"Could not determine the current world's identity; captured villager offers will not persist."
			);
			return;
		}
		if (!Files.exists(tradeCachePath)) {
			return;
		}

		try {
			int persistedPriceModifierCount = 0;
			for (VillagerTradeStorage.StoredVillager stored : VillagerTradeStorage.read(tradeCachePath)) {
				UUID villagerId = UUID.fromString(stored.id());
				MerchantOffers merchantOffers = VillagerTradeStorage.decodeOffers(stored.offers(), client.level);
				List<VillagerTradeStorage.StoredPriceModifiers> storedPriceModifiers = stored.priceModifiers();
				if (storedPriceModifiers != null) {
					persistedPriceModifierCount++;
				}
				if (storedPriceModifiers != null && storedPriceModifiers.size() != merchantOffers.size()) {
					throw new IllegalStateException(
							"Villager trade cache price modifier count does not match its offers."
					);
				}
				List<TradeOfferSnapshot> offers = new ArrayList<>(merchantOffers.size());
				for (int index = 0; index < merchantOffers.size(); index++) {
					var offer = merchantOffers.get(index);
					TradePriceModifierSnapshot currentModifiers =
							TradePriceModifierSnapshot.capture(offer, client.player);
					if (storedPriceModifiers != null) {
						currentModifiers = storedPriceModifiers.get(index).restore(currentModifiers);
					}
					offers.add(TradeOfferSnapshot.from(offer, priceMatcher, currentModifiers));
				}
				offers = List.copyOf(offers);
				capturedTradeOffers.put(
						villagerId,
						new CapturedVillagerTrades(
								villagerId,
								stored.name(),
								offers,
								stored.offers(),
								stored.priceModifiers() != null
						)
				);
			}
			VillagerTradeAnalyzer.LOGGER.info(
					"Loaded saved trade data for {} villagers; persisted price modifiers were available for {}.",
					capturedTradeOffers.size(),
					persistedPriceModifierCount
			);
			if (persistedPriceModifierCount < capturedTradeOffers.size()) {
				VillagerTradeAnalyzer.LOGGER.info(
						"Open the trading screen for cached villagers to refresh and persist their price modifiers."
				);
			}
		} catch (IOException | IllegalArgumentException | IllegalStateException exception) {
			tradeCacheWritable = false;
			capturedTradeOffers.clear();
			VillagerTradeAnalyzer.LOGGER.error(
					"Could not load villager trade data from {}. The existing cache will not be overwritten.",
					tradeCachePath,
					exception
			);
		}
	}

	private static void saveTradeCache() {
		if (tradeCachePath == null) {
			return;
		}

		List<VillagerTradeStorage.StoredVillager> storedVillagers = new ArrayList<>(capturedTradeOffers.size());
		for (CapturedVillagerTrades villager : capturedTradeOffers.values()) {
			if (villager.encodedOffers() == null) {
				tradeCacheWritable = false;
				VillagerTradeAnalyzer.LOGGER.error(
						"Could not save villager trade cache because offers for villager {} are not encoded.",
						villager.villagerId()
				);
				return;
			}
			storedVillagers.add(new VillagerTradeStorage.StoredVillager(
					villager.villagerId().toString(),
					villager.villagerName(),
					villager.encodedOffers(),
					villager.offers().stream()
							.map(offer -> VillagerTradeStorage.StoredPriceModifiers.from(offer.priceModifiers()))
							.toList()
			));
		}

		try {
			VillagerTradeStorage.write(tradeCachePath, storedVillagers);
			capturedTradeOffers.replaceAll((id, villager) -> new CapturedVillagerTrades(
					villager.villagerId(),
					villager.villagerName(),
					villager.offers(),
					villager.encodedOffers(),
					true
			));
			VillagerTradeAnalyzer.LOGGER.info(
					"Saved trade data and price modifiers for {} villagers.",
					capturedTradeOffers.size()
			);
		} catch (IOException exception) {
			tradeCacheWritable = false;
			VillagerTradeAnalyzer.LOGGER.error(
					"Could not save villager trade data to {}.",
					tradeCachePath,
					exception
			);
		}
	}

	private static boolean hasSamePersistentOfferData(
			List<TradeOfferSnapshot> previousOffers,
			List<TradeOfferSnapshot> currentOffers
	) {
		if (previousOffers.size() != currentOffers.size()) {
			return false;
		}
		for (int index = 0; index < previousOffers.size(); index++) {
			TradeOfferSnapshot previous = previousOffers.get(index);
			TradeOfferSnapshot current = currentOffers.get(index);
			if (previous.priceModifiers().baseInputCount() != current.priceModifiers().baseInputCount()
					|| previous.priceModifiers().currentInputCount() != current.priceModifiers().currentInputCount()
					|| previous.priceModifiers().demand() != current.priceModifiers().demand()
					|| previous.priceModifiers().specialPriceAdjustment()
							!= current.priceModifiers().specialPriceAdjustment()
					|| Float.compare(
							previous.priceModifiers().priceMultiplier(),
							current.priceModifiers().priceMultiplier()
					) != 0
					|| !sameItems(previous.inputs(), current.inputs())
					|| !sameItem(previous.output().stack(), current.output().stack())) {
				return false;
			}
		}
		return true;
	}

	private static boolean sameItems(List<TradeItemSnapshot> previous, List<TradeItemSnapshot> current) {
		if (previous.size() != current.size()) {
			return false;
		}
		for (int index = 0; index < previous.size(); index++) {
			if (!sameItem(previous.get(index).stack(), current.get(index).stack())) {
				return false;
			}
		}
		return true;
	}

	private static boolean sameItem(ItemStack previous, ItemStack current) {
		return ItemStack.isSameItemSameComponents(previous, current)
				&& previous.getCount() == current.getCount();
	}

	private static void clearPendingInteraction() {
		pendingInteraction = null;
		pendingInteractionLevel = null;
		pendingInteractionTick = 0;
	}

	private record VillagerSnapshot(String name, String profession) {
	}

	public record InteractedVillager(UUID id, String name) {
	}

	public record CapturedVillagerTrades(
			UUID villagerId,
			String villagerName,
			List<TradeOfferSnapshot> offers,
			JsonElement encodedOffers,
			boolean priceModifiersPersisted
	) {
		public CapturedVillagerTrades {
			offers = List.copyOf(offers);
		}
	}
}
