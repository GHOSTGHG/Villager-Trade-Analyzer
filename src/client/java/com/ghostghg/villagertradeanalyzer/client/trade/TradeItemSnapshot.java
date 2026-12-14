package com.ghostghg.villagertradeanalyzer.client.trade;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

public record TradeItemSnapshot(ItemStack stack, List<StoredEnchantmentSnapshot> storedEnchantments) {
	public TradeItemSnapshot(ItemStack stack) {
		this(stack, readStoredEnchantments(stack));
	}

	public TradeItemSnapshot {
		if (stack.isEmpty()) {
			throw new IllegalArgumentException("Trade item stack must not be empty.");
		}
		stack = stack.copy();
		storedEnchantments = List.copyOf(storedEnchantments);
	}

	@Override
	public ItemStack stack() {
		return stack.copy();
	}

	public String description() {
		String description = stack.getCount() + "x " + stack.getHoverName().getString();
		if (storedEnchantments.isEmpty()) {
			return description;
		}
		return description + " [" + storedEnchantments.stream()
				.map(StoredEnchantmentSnapshot::description)
				.collect(Collectors.joining(", ")) + "]";
	}

	public String itemId() {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static List<StoredEnchantmentSnapshot> readStoredEnchantments(ItemStack stack) {
		if (!stack.is(Items.ENCHANTED_BOOK)) {
			return List.of();
		}

		ItemEnchantments enchantments = stack.getOrDefault(
				DataComponents.STORED_ENCHANTMENTS,
				ItemEnchantments.EMPTY
		);
		return enchantments.keySet().stream()
				.map(enchantment -> new StoredEnchantmentSnapshot(
						enchantment.getRegisteredName(),
						enchantments.getLevel(enchantment),
						enchantment.is(EnchantmentTags.DOUBLE_TRADE_PRICE)
				))
				.sorted(Comparator.comparing(StoredEnchantmentSnapshot::id))
				.toList();
	}
}
