package com.ghostghg.villagertradeanalyzer.client.trade;

import com.ghostghg.villagertradeanalyzer.client.mixin.AbstractContainerScreenAccessor;
import com.ghostghg.villagertradeanalyzer.client.mixin.MerchantScreenAccessor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public final class MerchantAnalysisOverlay {
	private static final Identifier CLEAN_FONT_ID =
			Identifier.fromNamespaceAndPath("villager-trade-analyzer", "clean");
	private static final Style CLEAN_STYLE =
			Style.EMPTY.withFont(new FontDescription.Resource(CLEAN_FONT_ID));
	private static final int PANEL_MAX_WIDTH = 260;
	private static final int PANEL_MIN_WIDTH = 135;
	private static final int PANEL_MIN_USABLE_WIDTH = 50;
	private static final int PANEL_SCREEN_MARGIN = 6;
	private static final int PANEL_TO_SCREEN_GAP = 10;
	private static final int PANEL_PADDING = 8;
	private static final int CARD_GAP = 0;
	private static final int CARD_RADIUS = 7;
	private static final int CARD_HEADER_HEIGHT = 22;
	private static final int LINE_GAP = 2;
	private static final int OUTER_BACKGROUND = 0xEB12141A;
	private static final int CARD_BACKGROUND = 0xFF191C24;
	private static final int CARD_BORDER = 0xFF2D3342;
	private static final int CARD_HEADER = 0xFF222733;
	private static final int TEXT_PRIMARY = 0xFFF1F5F9;
	private static final int TEXT_SECONDARY = 0xFF9AA4B2;
	private static final int ACCENT = 0xFF60A5FA;
	private static final int GOOD_TEXT = 0xFF22C55E;
	private static final int GOOD_PILL = 0xFF123A2B;
	private static final int NORMAL_TEXT = 0xFFFACC15;
	private static final int NORMAL_PILL = 0xFF3A3318;
	private static final int BAD_TEXT = 0xFFEF4444;
	private static final int BAD_PILL = 0xFF3B1D22;
	private static final int NEUTRAL_PILL = 0xFF252B36;

	private MerchantAnalysisOverlay() {
	}

	public static void register(Screen screen) {
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterForeground(screen)
				.register(MerchantAnalysisOverlay::render);
	}

	private static void render(
			Screen screen,
			GuiGraphicsExtractor graphics
	) {
		if (!(screen instanceof MerchantScreen merchantScreen)) {
			return;
		}

		List<TradeOfferSnapshot> offers = TradeOfferReader.getCurrentOffers();
		int selectedIndex = ((MerchantScreenAccessor) (Object) merchantScreen)
				.villagerTradeAnalyzer$getSelectedOfferIndex();
		if (selectedIndex < 0 || selectedIndex >= offers.size()) {
			return;
		}

		MerchantScreenAccessor accessor = (MerchantScreenAccessor) (Object) merchantScreen;
		AbstractContainerScreenAccessor layoutAccessor =
				(AbstractContainerScreenAccessor) (Object) merchantScreen;
		int merchantLeft = layoutAccessor.villagerTradeAnalyzer$getLeftPos();
		int availableWidth = merchantLeft - PANEL_TO_SCREEN_GAP - PANEL_SCREEN_MARGIN;
		int desiredPanelWidth = Math.min(
				PANEL_MAX_WIDTH,
				Math.max(PANEL_MIN_WIDTH, screen.width / 4)
		);
		int panelWidth = Math.min(
				desiredPanelWidth,
				Math.min(availableWidth, screen.width - PANEL_SCREEN_MARGIN * 2)
		);
		int panelX = merchantLeft - PANEL_TO_SCREEN_GAP - panelWidth;
		if (availableWidth < PANEL_MIN_USABLE_WIDTH || panelWidth < PANEL_MIN_USABLE_WIDTH) {
			return;
		}

		TradeOfferSnapshot offer = offers.get(selectedIndex);
		Font font = screen.getFont();
		boolean compact = panelWidth < PANEL_MIN_WIDTH;
		int outerPadding = compact ? 4 : PANEL_PADDING;
		int cardPadding = compact ? 4 : PANEL_PADDING;
		int cardWidth = panelWidth - outerPadding * 2;
		List<Card> cards = createCards(offer, selectedIndex, offers.size(), compact);
		prepareCards(cards, font, cardWidth - cardPadding * 2, compact);

		int panelHeight = cards.stream().mapToInt(Card::height).sum()
				+ CARD_GAP * (cards.size() - 1) + outerPadding * 2;
		if (panelHeight > screen.height - PANEL_SCREEN_MARGIN * 2) {
			return;
		}

		int scrollOffset = (int) Math.round(accessor.villagerTradeAnalyzer$getTradeArea().getScrollAmount() / 20.0);
		int visibleRow = selectedIndex - scrollOffset;
		visibleRow = Math.max(0, Math.min(6, visibleRow));
		int selectedTradeY = layoutAccessor.villagerTradeAnalyzer$getTopPos() + 28 + visibleRow * 20;
		int panelY = clamp(
				selectedTradeY - panelHeight / 2,
				PANEL_SCREEN_MARGIN,
				screen.height - panelHeight - PANEL_SCREEN_MARGIN
		);
		int panelRight = panelX + panelWidth;
		drawRoundedRect(
				graphics,
				panelX,
				panelY,
				panelWidth,
				panelHeight,
				10,
				OUTER_BACKGROUND,
				CARD_BORDER
		);
		drawSpeechPointer(
				graphics,
				panelRight,
				panelY,
				panelHeight,
				selectedTradeY,
				merchantLeft - 1
		);

		int cardY = panelY + outerPadding;
		for (Card card : cards) {
			drawCard(graphics, font, card, panelX + outerPadding, cardY, cardWidth, compact);
			cardY += card.height() + CARD_GAP;
		}
	}

	private static List<Card> createCards(
			TradeOfferSnapshot offer,
			int offerIndex,
			int offerCount,
			boolean compact
	) {
		String tradeDescription = offer.inputs().stream()
				.map(item -> compact
						? item.stack().getHoverName().getString()
						: describeItem(item))
				.collect(Collectors.joining(" + "))
				+ "  →  " + (compact
						? offer.output().stack().getHoverName().getString()
						: describeItem(offer.output()));
		Card overview = new Card(
				compact ? "TRADE" : "Trade Analyzer",
				ACCENT,
				List.of(
						new TextLine("Trade " + (offerIndex + 1) + " / " + offerCount, TEXT_SECONDARY, false),
						new TextLine(tradeDescription, TEXT_PRIMARY, false)
				),
				Optional.empty()
		);

		Optional<TradeOfferSnapshot.OriginalPriceRating> rating = offer.originalPriceRating();
		Optional<VanillaTradePriceMatcher.InputPriceComparison> comparison =
				offer.referenceMatch().priceComparison()
						.filter(result -> !result.inputs().isEmpty())
						.map(result -> result.inputs().get(0));
		Badge badge = rating
				.map(value -> compact ? compactBadgeFor(value.rating()) : badgeFor(value.rating()))
				.orElseGet(() -> compact
						? new Badge("N/A", TEXT_SECONDARY, NEUTRAL_PILL)
						: new Badge("NO WIKI MATCH", TEXT_SECONDARY, NEUTRAL_PILL));
		String inputName = offer.inputs().isEmpty()
				? "items"
				: offer.inputs().get(0).stack().getHoverName().getString();
		String currentAndBase = compact
				? "Now " + offer.priceModifiers().currentInputCount() + " / Base "
						+ offer.priceModifiers().baseInputCount()
				: "Current " + offer.priceModifiers().currentInputCount()
						+ " · Base " + offer.priceModifiers().baseInputCount() + " " + inputName;
		String wikiRange = comparison
				.map(input -> compact
						? "Wiki " + input.referenceRange().description()
						: "Wiki " + input.referenceRange().description() + " " + input.wikiItem())
				.orElse("Wiki range unavailable");
		Card priceAnalysis = new Card(
				compact ? "PRICE" : "PRICE ANALYSIS",
				NORMAL_TEXT,
				List.of(
						new TextLine(currentAndBase, TEXT_PRIMARY, false),
						new TextLine(wikiRange, TEXT_SECONDARY, false)
				),
				Optional.of(badge)
		);

		Card nearbyOffers = new Card(
				compact ? "NEAR" : "NEARBY OFFERS",
				ACCENT,
				List.of(new TextLine(nearbyOfferDescription(offer, compact), TEXT_PRIMARY, false)),
				Optional.empty()
		);
		return List.of(overview, priceAnalysis, nearbyOffers);
	}

	private static String nearbyOfferDescription(TradeOfferSnapshot offer, boolean compact) {
		Optional<NearbyVillagerTracker.InteractedVillager> villager =
				TradeOfferReader.getCurrentVillager();
		if (villager.isEmpty()) {
			return compact ? "Open trade to compare." : "Open this trade with a Villager to compare nearby offers.";
		}

		VillagerTradeComparator.ComparisonResult comparison =
				VillagerTradeComparator.compareWithNearbyVillagers(offer, villager.orElseThrow().id());
		if (comparison.betterOffers().isEmpty()) {
			return compact ? "No better offers" : "No better offers nearby.";
		}

		VillagerTradeComparator.BetterOffer best = comparison.betterOffers().get(0);
		String inputName = offer.inputs().isEmpty()
				? "input"
				: offer.inputs().get(0).stack().getHoverName().getString();
		String villagerName = best.villagerLabel();
		int professionStart = villagerName.indexOf(" (");
		int professionEnd = professionStart < 0
				? -1
				: villagerName.indexOf(", ", professionStart);
		if (professionStart > 0 && professionEnd > professionStart) {
			String profession = villagerName.substring(professionStart + 2, professionEnd);
			int namespaceSeparator = profession.indexOf(':');
			if (namespaceSeparator >= 0) {
				profession = profession.substring(namespaceSeparator + 1);
			}
			villagerName = villagerName.substring(0, professionStart) + " · " + profession;
		}
		return compact
				? best.currentPrice() + "x · -" + best.cheaperBy() + " · " + villagerName
				: best.currentPrice() + " " + inputName + " now (base " + best.basePrice() + ") · "
						+ best.cheaperBy() + " fewer · " + villagerName;
	}

	private static String describeItem(TradeItemSnapshot item) {
		String name = item.stack().getHoverName().getString();
		if (item.storedEnchantments().isEmpty()) {
			return item.stack().getCount() + "× " + name;
		}
		String enchantments = item.storedEnchantments().stream()
				.map(enchantment -> readableEnchantmentName(enchantment.id())
						+ " " + enchantment.level())
				.collect(Collectors.joining(", "));
		return item.stack().getCount() + "× " + name + " (" + enchantments + ")";
	}

	private static String readableEnchantmentName(String id) {
		int namespaceSeparator = id.indexOf(':');
		String path = namespaceSeparator >= 0 ? id.substring(namespaceSeparator + 1) : id;
		String[] words = path.replace('_', ' ').split("\\s+");
		StringBuilder name = new StringBuilder();
		for (String word : words) {
			if (word.isEmpty()) {
				continue;
			}
			if (!name.isEmpty()) {
				name.append(' ');
			}
			name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return name.toString();
	}

	private static Badge badgeFor(TradeOfferSnapshot.PriceRating rating) {
		return switch (rating) {
			case PERFECT -> new Badge("PERFECT PRICE", GOOD_TEXT, GOOD_PILL);
			case GOOD -> new Badge("GOOD DEAL", GOOD_TEXT, GOOD_PILL);
			case NORMAL -> new Badge("FAIR PRICE", NORMAL_TEXT, NORMAL_PILL);
			case BAD -> new Badge("EXPENSIVE", BAD_TEXT, BAD_PILL);
		};
	}

	private static Badge compactBadgeFor(TradeOfferSnapshot.PriceRating rating) {
		return switch (rating) {
			case PERFECT -> new Badge("PERFECT", GOOD_TEXT, GOOD_PILL);
			case GOOD -> new Badge("GOOD", GOOD_TEXT, GOOD_PILL);
			case NORMAL -> new Badge("FAIR", NORMAL_TEXT, NORMAL_PILL);
			case BAD -> new Badge("HIGH", BAD_TEXT, BAD_PILL);
		};
	}

	private static int colorFor(TradeOfferSnapshot.PriceRating rating) {
		return switch (rating) {
			case PERFECT -> GOOD_TEXT;
			case GOOD -> GOOD_TEXT;
			case NORMAL -> NORMAL_TEXT;
			case BAD -> BAD_TEXT;
		};
	}

	private static void prepareCards(List<Card> cards, Font font, int textWidth, boolean compact) {
		for (Card card : cards) {
			card.prepare(font, textWidth, compact);
		}
	}

	private static void drawCard(
			GuiGraphicsExtractor graphics,
			Font font,
			Card card,
			int x,
			int y,
			int width,
			boolean compact
	) {
		int cardPadding = compact ? 4 : PANEL_PADDING;
		int headerHeight = compact ? 16 : CARD_HEADER_HEIGHT;
		drawRoundedRect(graphics, x, y, width, card.height(), CARD_RADIUS, CARD_BACKGROUND, CARD_BORDER);
		drawRoundedRect(
				graphics,
				x + 1,
				y + 1,
				width - 2,
				headerHeight,
				CARD_RADIUS - 1,
				CARD_HEADER,
				CARD_HEADER
		);
		graphics.fill(x + 1, y + headerHeight - 2, x + width - 1, y + headerHeight, CARD_HEADER);
		drawText(graphics, font, card.headerText(), x + cardPadding, y + (compact ? 3 : 6), card.headerColor());

		int bodyY = y + headerHeight + (compact ? 5 : 7);
		if (card.badge().isPresent()) {
			Badge badge = card.badge().orElseThrow();
			int badgeHeight = compact ? 14 : 18;
			int badgePadding = compact ? 4 : 8;
			int badgeWidth = Math.min(
					width - cardPadding * 2,
					font.width(styledText(badge.label(), true)) + badgePadding * 2
			);
			drawRoundedRect(
					graphics,
					x + cardPadding,
					bodyY,
					badgeWidth,
					badgeHeight,
					badgeHeight / 2,
					badge.background(),
					badge.background()
			);
			drawText(
					graphics,
					font,
					badge.text(),
					x + cardPadding + badgePadding,
					bodyY + (compact ? 3 : 4),
					badge.color()
			);
			bodyY += compact ? 17 : 23;
		}

		for (WrappedLine line : card.lines()) {
			drawText(graphics, font, line.text(), x + cardPadding, bodyY, line.color());
			bodyY += font.lineHeight + (compact ? 1 : LINE_GAP);
		}
	}

	private static void drawSpeechPointer(
			GuiGraphicsExtractor graphics,
			int panelRight,
			int panelY,
			int panelHeight,
			int targetY,
			int tipX
	) {
		int pointerHalfHeight = 7;
		int pointerY = clamp(targetY, panelY + 14, panelY + panelHeight - 14);
		int pointerBase = panelRight - 1;
		int pointerWidth = Math.max(0, tipX - pointerBase);
		for (int offsetY = -pointerHalfHeight; offsetY <= pointerHalfHeight; offsetY++) {
			int rowWidth = (int) Math.round(pointerWidth
					* (1.0 - Math.abs(offsetY) / (double) (pointerHalfHeight + 1)));
			if (rowWidth <= 0) {
				continue;
			}
			graphics.fill(pointerBase, pointerY + offsetY, pointerBase + rowWidth, pointerY + offsetY + 1, CARD_BORDER);
			graphics.fill(
					pointerBase + 1,
					pointerY + offsetY,
					pointerBase + rowWidth - 1,
					pointerY + offsetY + 1,
					OUTER_BACKGROUND
			);
		}
	}

	private static void drawRoundedRect(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int width,
			int height,
			int radius,
			int fill,
			int border
	) {
		if (width <= 0 || height <= 0) {
			return;
		}
		drawRoundedShape(graphics, x, y, width, height, radius, border);
		if (fill != border && width > 2 && height > 2) {
			drawRoundedShape(graphics, x + 1, y + 1, width - 2, height - 2, radius - 1, fill);
		}
	}

	private static void drawRoundedShape(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int width,
			int height,
			int radius,
			int color
	) {
		int cornerRadius = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
		for (int row = 0; row < height; row++) {
			int inset = 0;
			if (row < cornerRadius) {
				inset = cornerRadius - (int) Math.sqrt(
						cornerRadius * cornerRadius
								- (cornerRadius - row) * (cornerRadius - row)
				);
			} else if (row >= height - cornerRadius) {
				int distanceFromBottom = height - row - 1;
				inset = cornerRadius - (int) Math.sqrt(
						cornerRadius * cornerRadius
								- (cornerRadius - distanceFromBottom) * (cornerRadius - distanceFromBottom)
				);
			}
			int left = x + inset;
			int right = x + width - inset;
			graphics.fill(left, y + row, right, y + row + 1, color);
		}
	}

	private static void drawText(
			GuiGraphicsExtractor graphics,
			Font font,
			FormattedCharSequence text,
			int x,
			int y,
			int color
	) {
		graphics.text(font, text, x, y, color, false);
	}

	private static FormattedCharSequence styledText(String text, boolean bold) {
		Style style = bold ? CLEAN_STYLE.withBold(true) : CLEAN_STYLE;
		return Component.literal(text).withStyle(style).getVisualOrderText();
	}

	private static int clamp(int value, int minimum, int maximum) {
		if (maximum < minimum) {
			return minimum;
		}
		return Math.max(minimum, Math.min(maximum, value));
	}

	private record TextLine(String text, int color, boolean bold) {
	}

	private record Badge(String label, int color, int background) {
		private FormattedCharSequence text() {
			return styledText(label, true);
		}
	}

	private static final class Card {
		private final String heading;
		private final int headerColor;
		private final List<TextLine> textLines;
		private final Optional<Badge> badge;
		private FormattedCharSequence headerText;
		private List<WrappedLine> lines = List.of();
		private int height;

		private Card(String heading, int headerColor, List<TextLine> textLines, Optional<Badge> badge) {
			this.heading = heading;
			this.headerColor = headerColor;
			this.textLines = List.copyOf(textLines);
			this.badge = badge;
		}

		private void prepare(Font font, int textWidth, boolean compact) {
			headerText = styledText(heading, true);
			List<WrappedLine> wrappedLines = new ArrayList<>();
			for (TextLine textLine : textLines) {
				for (FormattedCharSequence line : font.split(
						Component.literal(textLine.text())
								.withStyle(textLine.bold() ? CLEAN_STYLE.withBold(true) : CLEAN_STYLE),
						textWidth
				)) {
					wrappedLines.add(new WrappedLine(line, textLine.color()));
				}
			}
			lines = List.copyOf(wrappedLines);
			int badgeHeight = badge.isPresent() ? (compact ? 20 : 23) : 0;
			int headerHeight = compact ? 16 : CARD_HEADER_HEIGHT;
			int headerPadding = compact ? 4 : 7;
			int bottomPadding = compact ? 3 : 8;
			int lineGap = compact ? 0 : LINE_GAP;
			int bodyHeight = lines.isEmpty()
					? 0
					: lines.size() * font.lineHeight + (lines.size() - 1) * lineGap;
			height = headerHeight + headerPadding + badgeHeight + bodyHeight + bottomPadding;
		}

		private int headerColor() {
			return headerColor;
		}

		private Optional<Badge> badge() {
			return badge;
		}

		private FormattedCharSequence headerText() {
			return headerText;
		}

		private List<WrappedLine> lines() {
			return lines;
		}

		private int height() {
			return height;
		}
	}

	private record WrappedLine(FormattedCharSequence text, int color) {
	}
}
