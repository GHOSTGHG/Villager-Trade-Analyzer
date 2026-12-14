package com.ghostghg.villagertradeanalyzer.client.trade;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

final class VillagerTradeStorage {
	private static final int FORMAT_VERSION = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private VillagerTradeStorage() {
	}

	static Optional<Path> resolveCachePath(Minecraft client) {
		String worldIdentity;
		IntegratedServer integratedServer = client.getSingleplayerServer();
		if (integratedServer != null) {
			worldIdentity = "singleplayer:"
					+ integratedServer.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
		} else {
			ServerData server = client.getCurrentServer();
			if (server == null || server.ip == null || server.ip.isBlank()) {
				return Optional.empty();
			}
			worldIdentity = "multiplayer:" + server.ip.trim().toLowerCase(Locale.ROOT);
		}

		String fileName = UUID.nameUUIDFromBytes(worldIdentity.getBytes(StandardCharsets.UTF_8)) + ".json";
		return Optional.of(client.gameDirectory.toPath()
				.resolve("config")
				.resolve("villager-trade-analyzer")
				.resolve("worlds")
				.resolve(fileName));
	}

	static List<StoredVillager> read(Path path) throws IOException {
		CacheFile cacheFile;
		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			cacheFile = GSON.fromJson(reader, CacheFile.class);
		} catch (JsonParseException exception) {
			throw new IOException("Villager trade cache contains invalid JSON.", exception);
		}

		if (cacheFile == null || cacheFile.version() != FORMAT_VERSION || cacheFile.villagers() == null) {
			throw new IOException("Villager trade cache has an unsupported or invalid format.");
		}
		for (StoredVillager villager : cacheFile.villagers()) {
			if (villager == null
					|| villager.id() == null
					|| villager.name() == null
					|| villager.offers() == null
					|| villager.offers().isJsonNull()) {
				throw new IOException("Villager trade cache contains an incomplete villager entry.");
			}
			if (villager.priceModifiers() != null
					&& villager.priceModifiers().stream().anyMatch(modifiers -> modifiers == null)) {
				throw new IOException("Villager trade cache contains incomplete price modifier data.");
			}
		}
		return cacheFile.villagers();
	}

	static MerchantOffers decodeOffers(JsonElement data, ClientLevel level) {
		return MerchantOffers.CODEC.parse(
				RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()),
				data
		).getOrThrow();
	}

	static JsonElement encodeOffers(MerchantOffers offers, ClientLevel level) {
		return MerchantOffers.CODEC.encodeStart(
				RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()),
				offers
		).getOrThrow();
	}

	static void write(Path path, Collection<StoredVillager> villagers) throws IOException {
		List<StoredVillager> entries = new ArrayList<>(villagers);
		Path parent = path.getParent();
		Files.createDirectories(parent);
		Path temporaryPath = path.resolveSibling(path.getFileName() + ".tmp");
		Files.writeString(
				temporaryPath,
				GSON.toJson(new CacheFile(FORMAT_VERSION, entries)),
				StandardCharsets.UTF_8
		);
		try {
			Files.move(
					temporaryPath,
					path,
					StandardCopyOption.ATOMIC_MOVE,
					StandardCopyOption.REPLACE_EXISTING
			);
		} catch (AtomicMoveNotSupportedException exception) {
			Files.move(temporaryPath, path, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	record StoredVillager(
			String id,
			String name,
			JsonElement offers,
			List<StoredPriceModifiers> priceModifiers
	) {
	}

	record StoredPriceModifiers(
			int baseInputCount,
			int currentInputCount,
			int demand,
			float priceMultiplier,
			int demandPriceAdjustment,
			int specialPriceAdjustment
	) {
		static StoredPriceModifiers from(TradePriceModifierSnapshot snapshot) {
			return new StoredPriceModifiers(
					snapshot.baseInputCount(),
					snapshot.currentInputCount(),
					snapshot.demand(),
					snapshot.priceMultiplier(),
					snapshot.demandPriceAdjustment(),
					snapshot.specialPriceAdjustment()
			);
		}

		TradePriceModifierSnapshot restore(TradePriceModifierSnapshot current) {
			return new TradePriceModifierSnapshot(
					baseInputCount,
					currentInputCount,
					demand,
					priceMultiplier,
					demandPriceAdjustment,
					specialPriceAdjustment,
					current.heroEffect()
			);
		}
	}

	private record CacheFile(int version, List<StoredVillager> villagers) {
	}
}
