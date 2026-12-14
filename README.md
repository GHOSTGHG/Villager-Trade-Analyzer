## Links
[![Available on GitHub](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg)](https://github.com/GHOSTGHG/Villager-Trade-Analyzer)
[![Available on Modrinth](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/modrinth_vector.svg)](https://modrinth.com/mod/villiger-trade-analyser)

# Villager Trade Analyzer

Eine Fabric-Mod für Minecraft Java Edition 26.3. Sie erkennt Handelsfenster,
liest Angebote aus und ordnet eindeutige Angebote den Referenzdaten der Minecraft
Wiki zu und vergleicht ihre aktuellen Eingabemengen mit den Wiki-Grundpreisbereichen.
Sie bewertet den unveränderten Grundpreis als schlecht, normal oder gut.

## Voraussetzungen

- JDK 25
- Visual Studio Code mit Extension Pack for Java

## In VS Code bauen und testen

- Zum Starten von Minecraft: `Terminal` → `Run Task...` → `Fabric: Minecraft starten`.
- Zum Bauen: `Terminal` → `Run Build Task` (Tastenkürzel `Ctrl+Shift+B`).

Minecraft muss für einen echten Test der Mod weiterhin gestartet werden. Die
Aufgabe erledigt den Gradle-Aufruf für dich und startet die Entwicklungsinstanz.

## Bauen per Terminal

Im Projektordner im VS-Code-Terminal ausfuehren:

```powershell
.\gradlew.bat build
```

Das Mod-JAR liegt anschliessend unter `build\libs\villager-trade-analyzer-1.0.0.jar`.

## In Minecraft testen

1. `.\gradlew.bat runClient` ausfuehren, um Minecraft mit der Mod-Entwicklungsumgebung zu starten.
2. Im Startprotokoll nach `Villager Trade Analyzer initialized.` suchen.
3. Mit einem Villager handeln. Im Protokoll sollten `Read N villager trade offers.`, Einträge wie `Trade 1: 1x Emerald -> 1x ...` und für eindeutig zugeordnete Angebote `price comparison` erscheinen. Die Zeile nennt auch die Abweichung, zum Beispiel `2 cheaper than Wiki minimum`; bei fehlenden oder mehrdeutigen Treffern wird kein Preisvergleich ausgegeben. Solange das Handelsfenster geöffnet ist, werden neue Trades und Preisänderungen erkannt und erneut mit ihrer Analyse protokolliert; unveränderte Trades werden nicht wiederholt. Preisänderungen zeigen Nachfrage- und Sonderpreis-Anpassungen, den Hero-of-the-Village-Timer sowie geschätzte Gossip- und Restock-Zeitpunkte. Beim Schließen wird `Villager trade screen closed.` protokolliert. Nach einem Rejoin sollte `Loaded saved trade data for N villagers.` erscheinen.
4. Links neben dem Handelsfenster erscheint eine dunkle, abgerundete Overlay-Sprechblase mit einem Zeiger auf den ausgewählten Trade. Sie enthält drei Karten: `Trade Analyzer`, `PRICE ANALYSIS` und `NEARBY OFFERS`. Bei schmalem Platz wechselt sie automatisch zu einer kompakten Variante. Die Schrift ist IBM Plex Sans und wird lokal mit der Mod mitgeliefert. Sind günstigere Angebote anderer erfasster Villager innerhalb von 16 Blöcken bekannt, werden das beste davon, der Preisabstand und der Villagername angezeigt. Die Wiki-Spanne wird in 40 % günstig, 20 % normal und 40 % teuer unterteilt; die Grenzen werden auf ganze Smaragde gerundet. Wenn selbst für die kompakte Ansicht nicht genug Bildschirmplatz bleibt, wird das Panel ausgeblendet, statt abgeschnitten zu werden.
5. Erwachsene Villager innerhalb von 16 Blöcken werden einmal pro Sekunde erkannt. Neue Villager, Berufsänderungen und Villager, die den Erkennungsbereich verlassen, werden im Protokoll vermerkt.
   Villager-Angebote werden vom Spiel erst beim Öffnen des Handelsfensters an den Client gesendet. Sprich daher jeden Villager, dessen Angebote du vergleichen möchtest, mindestens einmal an. Die erfassten Angebote werden lokal pro Welt bzw. Server gespeichert und nach einem Rejoin wieder geladen. Die Cache-Dateien liegen unter `config\villager-trade-analyzer\worlds` im jeweiligen Minecraft-Spielverzeichnis.
   Wenn für mindestens zwei Villager in der Nähe dieselben Angebote erfasst wurden, vergleicht die Mod deren aktuell berechnete Eingabepreise einschließlich gespeicherter Sonderpreis-Rabatte und Nachfrageaufschläge. Im Panel werden aktueller Preis, Basispreis und der Preisabstand angezeigt. Das beste Angebot erscheint als einzelne, strukturierte Zeile mit dem Tag `[TRADE_ANALYZER][BEST_OFFER]`; `bestCurrentInput` nennt den niedrigsten aktuellen Preis, `winners` die günstigsten Villager und `offers` die aktuellen und Basispreise aller Kandidaten. Die Zeile wird nur bei neuen oder geänderten Vergleichen ausgegeben. Aktueller Preis und Preis-Modifikatoren werden explizit zusammen mit den Angeboten lokal gespeichert und beim Rejoin wieder geladen. Ältere Cache-Dateien erhalten diese Zusatzdaten beim nächsten Öffnen des jeweiligen Handelsfensters. Da Minecraft die Angebote eines Villagers erst beim Öffnen seines Handelsfensters an den Client sendet, zeigt der Vergleich bis zum nächsten Öffnen den zuletzt erfassten Preis.
6. Für einen normalen Minecraft-Start das gebaute JAR in den `mods`-Ordner
   einer Minecraft-Installation mit Fabric Loader 0.20.1 für Minecraft 26.3
   legen. Eine Fabric-API-Installation wird benötigt.

## Preisreferenz

Die Preisreferenz in `src\main\resources\assets\villager-trade-analyzer\vanilla-trade-prices.json`
enthält die Standard-Handelstabellen für Java-Villager aus der
[Minecraft Wiki: Trading](https://minecraft.wiki/w/Trading). Mengenbereiche
bleiben als Minimum und Maximum erhalten. Experimentelle Trade-Rebalance-
Angebote und der Wandering Trader sind nicht enthalten. Beim Zuordnen werden
Basis-Mengen und Preis-Multiplikator berücksichtigt; identische Angebote
mehrerer Berufe werden als eine Referenz geführt.

Die mitgelieferte Schrift IBM Plex Sans steht unter SIL Open Font License 1.1;
die zugehörige Lizenz liegt neben der Schriftdatei in
`src\main\resources\assets\villager-trade-analyzer\font\OFL.txt`.

Die übernommenen Tabellendaten sind der Minecraft Wiki zugeordnet und unter
CC BY-NC-SA 3.0 lizenziert; die Projektlizenz ändert diese Datenlizenz nicht.
Die Zuordnung erfolgt über Minecraft-Item-IDs und berücksichtigt Varianten wie
farbige Wolle oder Boote. Wenn mehrere Wiki-Einträge passen oder keiner sicher
passt, wird kein einzelner Referenzpreis zugewiesen. Da Villager-Beruf und -Stufe
im Handelsfenster noch nicht erfasst werden, können mehrere passende Wiki-Einträge
als mehrdeutig ausgewiesen werden.
Gleiche Angebote derselben Profession werden über mehrere Karriere-Stufen zu
einer Referenz zusammengefasst; die enthaltenen Stufen bleiben in der Referenz
sichtbar.
Bei verzauberten Büchern protokolliert die Mod Enchantment-ID und -Level. Für ein
Buch mit genau einem gespeicherten Enchantment wird zusätzlich der levelabhängige
Wiki-Preisbereich berechnet; bei Enchantments mit doppeltem Handelspreis wird die
Wiki-Regel ebenfalls angewendet. Der berechnete Bereich ist der Grundpreis vor
Nachfrage-, Ruf- und Effekt-Rabatten.
Die Grundpreis-Bewertung und aktuelle Preisfarbe verwenden drei Abschnitte der
Wiki-Spanne: die unteren 40 Prozent sind gut, die mittleren 20 Prozent normal
und die oberen 40 Prozent schlecht. Die Abschnittsgrenzen werden auf ganze
Smaragde gerundet. Ist im Wiki nur ein einzelner Preiswert angegeben, gilt die
Bewertung als normal. Bei mehrdeutigen oder fehlenden Wiki-Referenzen wird keine
Bewertung ausgegeben.
Die Laufzeit aktiver Hero-of-the-Village-Effekte wird aus dem Effekt-Timer gelesen.
Gossip- und Restock-Zeitangaben sind ausdrücklich Schätzungen; die genaue Gossip-
Zusammensetzung und ein konkreter Restock-Zeitpunkt sind nicht im Client verfügbar.

## Projektstruktur

- `src\main\java`: gemeinsame Mod-Initialisierung
- `src\client\java`: clientseitiger Einstiegspunkt
- `src\client\java\...\client\trade\MerchantAnalysisOverlay.java`: Analysefenster im Handelsbildschirm
- `src\client\java\...\client\mixin\MerchantScreenAccessor.java`: liest den ausgewählten Trade aus
- `src\main\resources\assets\villager-trade-analyzer\font`: Overlay-Schrift und Minecraft-Fontdefinition
- `src\main\resources\fabric.mod.json`: Metadaten und Fabric-Einstiegspunkte
- `src\main\resources\villager-trade-analyzer.mixins.json`: clientseitige Mixin-Konfiguration

## Lizenz

MIT-License (siehe `LICENSE`).

