# Das Logo ist ein TikZ-Fragment aus den Stammdaten

Löst ADR-0012 ab.

Die Stammdaten nennen das Logo als Datei: `logo: logo.tex`, ein relativer Pfad
gilt ab dem Verzeichnis der Stammdaten. Ohne Eintrag gibt es kein Logo. Die
Datei ist ein LaTeX-Fragment, das die Zeichnung als Makro definiert. Beide
eingebauten Designs setzen es oben links auf der ersten Seite, in derselben
Grundhöhe von 12 mm und ohne Raum einzunehmen; `helsinki` auf der Höhe der
Firmierung (#370).

Der Weg ins PDF:

- `YamlLoader.loadSellerConfig` liest die Datei beim Einlesen. `SellerConfig`
  trägt sie als `Logo` mit Pfad und Bytes. Fehlt sie oder hat sie eine andere
  Endung als `.tex`, bricht das Einlesen ab und nennt beide Dateien.
- Der Renderer liefert den Platzhalter `LOGO` als Schalter, leer oder `logo`,
  und die Datei als `logo.tex` in den Quellen des Satzes, aber nur, wenn die
  Vorlage `<<LOGO>>` enthält (`Template.uses`).
- `LatexCompiler` legt die Datei neben die `.tex`, und sie geht mit Namen und
  Inhalt in die Trailer-ID ein.
- Die Vorlage liest sie mit `\input` in der Präambel, setzt die Zeichnung in
  eine `tikzpicture` und bestimmt Ort und Höhe.

Der Vertrag des Fragments:

```latex
\newfontfamily{\markenschrift}{…}[…]     % Schrift und Farben selbst
\definecolor{markenblau}{HTML}{…}
\newcommand{\logoskalierung}{1.2}        % optional, Vorgabe 1
\newcommand{\logozeichnung}{…}           % Pflicht: der Rumpf der tikzpicture
```

- `\logozeichnung` zeichnet in TikZ.
- `\logoskalierung` ist ein Faktor auf die Höhe, die das Design einem Logo
  gibt: `1.2` heißt 20 % größer. Ohne ihn gilt 1 (`\providecommand` in der
  Vorlage). Er gilt für jedes Design gleich, weil beide dieselbe Grundhöhe
  haben.
- Farben (`\definecolor`) und Schrift (`\newfontfamily`) bringt das Fragment
  selbst mit. Zugesichert ist nur, dass TikZ, fontspec und xcolor geladen sind:
  fontspec und xcolor lädt die Grundlage (ADR-0022), TikZ jede Vorlage.
- Eigene Hilfsmakros benennt es so, dass sie nicht mit der Vorlage
  kollidieren. Ein doppelt definierter Name bricht laut ab, nicht still.

## Warum

**Ein Fragment ist kein Design.** Ein Logo bekommt keine Werte, ruft keine
Makros des Renderers und hängt an keiner Rechnungsart. Es kann eine Rechnung
nicht unvollständig machen, nur hässlich oder ungültig, und ungültig fängt die
PDF/A-Prüfung (ADR-0047). Ein eigenes Design dagegen kann eine Pflichtangabe
verlieren und wird deshalb bei jeder Rechnung zurückgelesen (ADR-0036).

**TikZ und keine Bilddatei.** Der Treiber `luatex.def` von graphicx gibt jedem
über `\includegraphics` eingebundenen PDF eine Transparenzgruppe mit
(`\Gread@transgrouptrue`), und die verbietet PDF/A-1 (ISO 19005-1, 6.4).
Nachgemessen mit veraPDF 1.30 in #197: Ein sauberes Vektor-PDF ist nach dem
Einbinden nicht mehr konform, ohne die Gruppe ist es das wieder. Ein
TikZ-Fragment erzeugt keine. PDF und PNG blieben möglich, die Endung bestimmte
dann die Art; sie bräuchten eine Umdefinition von `\Gread@pdf` und die Prüfung
auf Alphakanal und CMYK. Wie aus einem Bild ein Fragment wird, erklärt der
`rechnung`-Skill (#569).

**`\input` einer Datei statt eines Werts.** Das Fragment geht nicht durch die
Werte, also weder durch die Maskierung noch durch die Prüfungen von `fillIn`
(ADR-0042). Ein Fehler darin nennt im Protokoll `logo.tex`, nicht eine Zeile
des erzeugten `.tex`; `erzeuge` ergänzt dann den eingetragenen Pfad.

**Die Vorlage entscheidet, der Renderer befolgt sie.** Ob ein Design das Logo
setzt, weiß nur seine Vorlage. Der Renderer fragt ihren Platzhalter, nicht das
Design: Jeder Platzhalter der Vorlage bekommt einen Wert, aber keine Vorlage
muss jeden Wert setzen (ADR-0042). Eine Vorlage ohne `<<LOGO>>` bekommt die
Datei gar nicht erst, sonst ginge sie in die Trailer-ID ein, und dasselbe
Blatt ergäbe mit und ohne Logo-Eintrag verschiedene PDFs. Heute setzen beide
eingebauten Designs das Logo; ein eigenes darf es übergehen.

**Der Faktor steht in der Logodatei** (#199). Die Vorlage bringt jedes Logo
auf dieselbe Höhe, und ein breites wird dabei klein: Eine Wortmarke, dreimal so
breit wie hoch, behält in `prag` gut 46 mm, und ihre Unterzeile ist kaum
lesbar. Wie breit ein Logo ist, weiß nur das Logo, also auch der Faktor. Er
braucht so keinen Schlüssel in den Stammdaten, keinen Platzhalter und keine
Zahl mit Punkt statt deutschem Komma aus dem Renderer. Weil beide Designs
dieselbe Grundhöhe haben, passt ein Faktor, der für das eine gewählt ist, auch
im anderen (#370).

**`\directlua` läuft auch ohne Shell-Escape.** Wer das Fragment schreibt,
kann damit Code ausführen. Das ist hinnehmbar: Stammdaten und Fragment gehören
demselben Menschen, der das Programm aufruft, und er könnte dasselbe auch ohne
den Umweg.

## Verworfen

- **Das Beispiellogo als Vorgabe ohne Eintrag.** Auf der Rechnung eines anderen
  Rechnungsstellers stünde eine erfundene Firma.
- **Ein Hinweis, wenn das Design kein Logo setzt.** Der Renderer müsste die
  Designs kennen, oder dieselbe Tatsache stünde in Kotlin und in der Vorlage.
- **Das Fragment als roher Wert durch die Werte.** Es bräuchte einen eigenen
  Typ für unmaskiertes LaTeX, eine Ausnahme bei der Prüfung auf `\\` und ein
  Verbot von `<<`, damit `fillIn` nichts darin ersetzt.
- **Ein absoluter Pfad in `\input`.** `escapeLatex` macht aus `_` ein `\_`, und
  das kennt `\input` nicht; dazu `%`, `#` und Leerzeichen in Verzeichnisnamen.
  Eine zweite Maskierung nur für Pfade, statt die Datei unter festem Namen
  danebenzulegen.
- **Base64 in den Stammdaten.** Unlesbar, und das Nachbauen einer alten
  Rechnung hängt ohnehin schon an den Stammdaten.
- **Nur die Dateien in die Trailer-ID, die LuaLaTeX tatsächlich gelesen hat**
  (`-recorder`). Die ID muss vor dem Lauf feststehen, die Liste der gelesenen
  Dateien gibt es erst danach.
- **`erzeuge` sucht im `.tex` nach `\input{logo}`.** Das Kommando wüsste dann,
  wie Vorlagen ein Logo einbinden.
- **Ein Schlüssel `logo-skalierung` in den Stammdaten** (#199). Der Faktor
  gehörte dann nicht zum Logo, und der Renderer bräuchte einen Platzhalter mit
  englischem Dezimalpunkt.
- **Der Faktor in der Rechnungsdatei.** Alle Rechnungen eines
  Rechnungsstellers sehen gleich aus (ADR-0041).
- **Ein Faktor je Design.** Er hätte den Vertrag des Fragments zweigeteilt,
  für eine Frage, die das Blatt beantwortet (#370).
- **Eine Begrenzung des Faktors in der Vorlage** mit `\ifdim`: Rechnen in TeX
  für einen Fehler, den man sofort am Blatt sieht. Die Grenze nennt der
  Kommentar jeder Vorlage, in beiden gut 2.
- **Eine Probe des Fragments in einem eigenen LuaLaTeX-Lauf.** Ein zweiter
  Satzweg bei jedem Aufruf. Stattdessen nennt die Meldung eines gescheiterten
  Satzes oder eines ungültigen PDF/A das Logo samt Pfad.

## Konsequenzen

- **Wer das Logo austauscht und eine alte Rechnung nachbaut, bekommt das neue
  Logo**, so wie bei einer geänderten Anschrift. Die gültige Rechnung ist das
  archivierte PDF.
- **Stammdaten mit einem Verweis ins Leere sind kaputt**, auch für
  `abschlaege`, das das Logo nicht braucht.
- **`parseSellerConfig` lehnt einen Logo-Eintrag ab**: Ohne Datei gibt es kein
  Verzeichnis, gegen das der Pfad gälte. Tests setzen das Logo über `copy()`.
- **`SellerConfig` trägt den Pfad zweimal**: `logoFile`, wie er in der YAML
  steht, und `logo`, gelesen. Eine eigene Klasse nur für die YAML hätte das
  vermieden, um den Preis eines Umbaus aller Stammdaten-Felder für eines.
- **`logo.*` ist im Satz-Ordner belegt.** Ein eigenes Design darf unter
  `dateien/` keine Datei dieses Namens mitbringen (ADR-0036).
- **Die Vergleichsdateien zeigen das Logo nicht**, nur `\input{logo}` und
  `\logozeichnung`. Gesetzt wird es im Pflichtangaben-Netz in beiden Designs
  bei jeder Rechnungsart, damit die PDF/A-Prüfung es überall sieht; den Fall
  ohne Logo trägt der Lauf für das Einzelunternehmen. Dass der Faktor
  ankommt, misst `ToolchainIntegrationTest`. Dass eine Vorlage ohne `<<LOGO>>`
  keine Datei bekommt, prüft `TemplateTest` an `uses`.

## Aus ADR-0012

Inhaltlich bleibt alles, was heute gilt; der Nachtrag steht jetzt im Text.
Weggefallen sind:

- **„`helsinki` übergeht es“** und **„So ergibt `helsinki` mit und ohne
  Logo-Eintrag Byte für Byte dasselbe PDF“.** Seit #370 setzt auch `helsinki`
  das Logo.
- **„Ein Fragment ist kein mitgebrachtes Design“** mit der Begründung aus
  ADR-0011. Eigene Designs gibt es seit ADR-0036; der Unterschied ist jetzt,
  dass ein Design eine Pflichtangabe verlieren kann und ein Logo nicht.
- **`RenderedInvoice.files`**, `checkLineBreaks` und der `PflichtangabenTest`
  als Namen: Die Dateien stehen heute in `PdfSources`, die Prüfungen in
  `fillIn` (ADR-0042), das Netz in `MandatoryDetails` (ADR-0039).
- Geschichte: der Rumpf der `tikzpicture` als ganze Datei vor #199 und die
  Pixelgleichheit von `helsinki` ohne Logo nach #370.

Entschieden in #198, vorbereitet in #197, ausgebaut in #199 und #370.
