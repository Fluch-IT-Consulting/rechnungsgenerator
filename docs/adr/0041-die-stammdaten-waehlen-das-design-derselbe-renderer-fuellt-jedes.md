# Die Stammdaten wählen das Design, derselbe Renderer füllt jedes

Löst ADR-0011 ab. Eigene Designs neben den Stammdaten regelt ADR-0036.

Die Stammdaten wählen das Design der Rechnung: `design: prag`, ohne Eintrag
`helsinki`. Eingebaut sind `helsinki` und `prag`; daneben kann eine Wurzel
eigene Designs haben (ADR-0036). Jedes Design ist ein Ordner mit
`design.yaml`, `vorlage.tex` und je Sprache einer Sprachdatei (#621), und
jedes füllt derselbe Renderer mit denselben Werten und Makroaufrufen.

Wo die Grenze zwischen Renderer und Vorlage läuft, sagt ADR-0017: Der Renderer
entscheidet, *ob* etwas dasteht, die Vorlage, *wie* und *wo*. Für die Designs
heißt das:

- **Feste Texte gehören zum Design.** Ob es „Rechnungsnr.“ heißt oder
  „Rechnungsnummer“, „Nettobetrag“ oder „Zwischensumme (netto)“, entscheidet
  die Vorlage, in ihrer Sprachdatei (ADR-0037).
- **Ein Wortlaut mit fachlicher Aussage kommt aus Kotlin**, auch wenn er als
  Beschriftung dasteht: `ZEITRAUM_BESCHRIFTUNG` sagt auf einer
  Abschlagsrechnung „Voraussichtlicher Leistungszeitraum“ (UStAE 14.8), und
  eine Vorlage, die fest „Leistungszeitraum“ schriebe, wäre dort falsch.
- **Was an der Rechnungsart hängt, entscheidet Kotlin einmal**, in den `when`
  ohne `else`, und nicht jedes Design für sich ohne Compiler. Die
  Rechnungsarten bleiben die geschlossene Menge, die jedes Design vollständig
  beantwortet.

## Warum

**Der Generator soll auch für andere Rechnungssteller taugen**, und nicht
jeder will aussehen wie der Lebenslauf des Autors. `prag` kam mit dem
Vokabular aus, das #188 für `helsinki` geschnitten hat: kein zweiter
Renderer und kein Makro am Renderer vorbei.

**In den Stammdaten, nicht je Rechnung.** Alle Rechnungen eines
Rechnungsstellers sehen gleich aus. Ein Schalter am Kommando müsste bei jedem
Aufruf richtig gesetzt werden, und zwei Rechnungen derselben Reihe sähen
verschieden aus, nur weil einer ihn vergaß.

**Die Bankverbindung steht in `prag` nur im Fuß**, auf jedem Dokument, als
Angabe des Briefbogens und nicht als Zahlungsaufforderung, wie `helsinki` mit
der IBAN in seiner Fußzeile. `\bankblock` ist in `prag` definiert und leer;
der Renderer ruft ihn weiter nur bei `requestsPayment` auf. Ob ein Dokument
zur Zahlung auffordert, zeigt dort allein der Satz zum Zahlungsziel.

**Je Rechnungsart der Inhalt, je Design und Sprache das Satzbild** (#204).
Eine Vergleichsdatei mit der ganzen Vorlage je Art änderte sich bei jeder
Änderung am Satzbild mehrfach wortgleich. Deshalb gibt es zwei Sorten:

- **Je Art und Sprache eine Inhalts-Datei**, `<art>-inhalt.tex` und
  `<art>-en-gb-inhalt.tex`: die nicht leeren Werte aus
  `InvoiceRenderer.values()`, je Wert `<<NAME>>` und darunter der Wert. Die
  Werte hängen nicht am Design, deshalb gilt eine Datei für jedes.
- **Je Design und Sprache ein Volltext** an der gewöhnlichen Rechnung, etwa
  `rechnung-erwartet.tex` und `prag-englische-rechnung-erwartet.tex`.

Wie ein Design die Makros der Werte definiert, steht wortgleich in seinem
Volltext; dass jede Art auf dem Blatt richtig erscheint, prüft das
Pflichtangaben-Netz (ADR-0039).

**Die Namen sind `helsinki` und `prag`** (#324). Frühere Namen nimmt das
Programm nicht an, auch nicht mit Warnung: Eine Zuordnung müsste der Code
dauerhaft mitführen, für eine Zeile, die sich in den Stammdaten einmal ändern
lässt.

## Verworfen

- **Die Wahl per Schalter oder je Rechnung.** Siehe oben.
- **Ein zweiter Renderer je Design.** Er wiederholte jede Entscheidung über
  die Rechnungsarten, und die `when` ohne `else` hielten nur die Arten
  zusammen, nicht die Designs untereinander.
- **Die Bank in `prag` als dritte Fußspalte nur bei `requestsPayment`.** Auf
  dem Storno hätte der Fuß ein Loch. Ebenso ein Bankblock im Textfluss
  zusätzlich zum Fuß: Dann stünde die Bank zweimal auf dem Blatt.
- **Ein Volltext je Design und Art.** Siehe oben.
- **Die früheren Namen mit Warnung annehmen.** Siehe oben.
- Aus #188, als das Vokabular für zwei Designs geschnitten wurde:
  - **Werte als `\newcommand` statt Platzhalter.** Namensregeln, Kollisionen
    und Expansionsfallen; die Prüfungen beim Füllen wären neu zu bauen.
  - **Fertige Fußblöcke** für Anschrift, Steuer und Bank. `helsinki`
    verteilt dieselben Angaben anders auf zwei Zeilen als `prag` auf drei
    Spalten; der Renderer müsste das Design kennen.
  - **Kopfangaben als Folge aus dem Renderer.** Reihenfolge und Beschriftung
    lägen in Kotlin.
  - **Bedingungen über `\ifblank` hinaus**, siehe ADR-0017.

## Konsequenzen

- **Ein neues eingebautes Design** ist ein Ordner unter `designs/`, ein
  Eintrag in `Design.BUILT_IN`, je Sprache ein Volltext und ein Eintrag mit
  den Seitenzahlen in `PflichtangabenRun.designs`. Was im Ordner stehen muss,
  sagen ADR-0036 und der Vertrag der Designs (#622). Braucht es ein Wort, das
  das Vokabular nicht hat, ist das die Frage aus ADR-0017.
- **Jedes eingebaute Design kostet Build-Zeit**: Das Pflichtangaben-Netz
  setzt jedes Beispiel in jedem Design und jeder Sprache.

## Aus ADR-0011

Inhaltlich bleibt alles, was heute gilt. Weggefallen sind:

- **„Mitgebrachte Designs“ unter „Verworfen“.** ADR-0036 hat sie entschieden.
- **Die Nachträge zur Beschriftung der Summen und zu `ZAHLUNGSANGABE`.** Sie
  betreffen das Vokabular und stehen in ADR-0017.
- **Die Vorlagen als `templates/helsinki.tex` und `templates/prag.tex`**,
  `checkMacros` und `checkPlaceholders`: Seit #621 ist jedes Design ein Ordner,
  und die Prüfungen heißen heute `TemplateCheck`.
- Geschichte: die Asymmetrie der Vergleichsdateien vor #204, die alten Namen
  `balken` und `raster` und die Build-Zeit in Läufen.

Entschieden in #189, vorbereitet in #187 und #188, ausgebaut in #204, #211,
#217 und #324.
