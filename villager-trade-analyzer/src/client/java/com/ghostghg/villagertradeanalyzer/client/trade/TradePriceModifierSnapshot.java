package com.ghostghg.villagertradeanalyzer.client.trade;

import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.MerchantOffer;

import java.util.Optional;

public record TradePriceModifierSnapshot(
		int baseInputCount,
		int currentInputCount,
		int demand,
		float priceMultiplier,
		int demandPriceAdjustment,
		int specialPriceAdjustment,
		Optional<HeroEffectSnapshot> heroEffect
) {
	public static TradePriceModifierSnapshot capture(MerchantOffer offer, Player player) {
		int baseInputCount = offer.getBaseCostA().getCount();
		int currentInputCount = offer.getCostA().getCount();
		int demand = offer.getDemand();
		float priceMultiplier = offer.getPriceMultiplier();
		int demandPriceAdjustment = Math.max(
				0,
				Mth.floor(baseInputCount * demand * priceMultiplier)
		);

		MobEffectInstance heroEffect = player.getEffect(MobEffects.HERO_OF_THE_VILLAGE);
		Optional<HeroEffectSnapshot> heroSnapshot = Optional.ofNullable(heroEffect)
				.map(effect -> new HeroEffectSnapshot(
						effect.getAmplifier() + 1,
						effect.getDuration(),
						effect.isInfiniteDuration()
				));

		return new TradePriceModifierSnapshot(
				baseInputCount,
				currentInputCount,
				demand,
				priceMultiplier,
				demandPriceAdjustment,
				offer.getSpecialPriceDiff(),
				heroSnapshot
		);
	}

	public int netPriceAdjustment() {
		return currentInputCount - baseInputCount;
	}

	public String netPriceDescription() {
		int adjustment = netPriceAdjustment();
		if (adjustment < 0) {
			return (-adjustment) + " below base price";
		}
		if (adjustment > 0) {
			return adjustment + " above base price";
		}
		return "unchanged from base price";
	}

	public record HeroEffectSnapshot(int level, int remainingTicks, boolean infinite) {
		public String remainingTime() {
			if (infinite) {
				return "no expiration";
			}
			int totalSeconds = Math.max(0, remainingTicks / 20);
			return String.format("%d:%02d", totalSeconds / 60, totalSeconds % 60);
		}
	}
}
