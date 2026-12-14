package com.ghostghg.villagertradeanalyzer.client.trade;

public record StoredEnchantmentSnapshot(String id, int level, boolean doublesTradePrice) {
	public String description() {
		return id + " level " + level + (doublesTradePrice ? " (double trade price)" : "");
	}
}
