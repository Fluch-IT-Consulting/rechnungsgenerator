# Die Rechnungsdatei wählt die Währung, die Sprachdatei setzt ihr Zeichen

Löst ADR-0026 ab. ADR-0027, die Umrechnung der Umsatzsteuer, gilt weiter.

Eine Rechnung steht ganz in einer Währung. Welche, sagt die Rechnungsdatei
neben Art und Sprache: `waehrung: USD`, ohne Eintrag `EUR`. Die Währung ist
ein Code nach ISO 4217, `Currency` in `core.values`, eine geschlossene Menge:
`EUR`, `USD`, `GBP`, `PLN`, `CZK`, `RON`, `SEK`, `NOK` und `CHF`. Jeder andere
Wert bricht beim Einlesen ab, mit Datei, Wert und den zulässigen Codes.

- **Umsatzsteuer in Fremdwährung nur mit Umrechnung.** Steht Kategorie S in
  einer anderen Währung als Euro, verlangt `WAEHRUNG_MIT_UMSATZSTEUER` die
  Umrechnung aus ADR-0027. Auf Abschlags- und Schlussrechnung geht es gar
  nicht (`WAEHRUNG_MIT_UMSATZSTEUER_AUF_DIESER_ART_NICHT_MOEGLICH`). Jede
  andere Kategorie ist in jeder Währung zulässig, auch Z und G.
- **Das Blatt.** Der Renderer liefert den Code als Platzhalter
  `<<WAEHRUNG>>`, die Vorlage reicht ihn als `\waehrung` an die Sprachdatei.
  Die kennt je Code ein `\zeichen…` und setzt es in `\betrag` an die Stelle
  ihrer Sprache. Für Euro, US-Dollar und Pfund ist es das Zeichen: Deutsch
  `4.400,00 $`, Englisch `£8,217.50` und `−£200.00`. Für die übrigen ist es der
  Code: Deutsch `1.000,00 PLN`, Englisch `PLN 1,000.00`, der Abstand im
  englischen Zeichen (`\newcommand{\zeichenPLN}{PLN~}`).
- **Das Design.** Welche Währungen ein Design setzt, nennt seine
  `design.yaml` unter `waehrungen` (ADR-0036). Eine Rechnung in einer anderen
  lehnt `WAEHRUNG_NICHT_IM_DESIGN` ab (#625). Die eingebauten setzen jede.
- **Die E-Rechnung.** `InvoiceCurrencyCode` (BT-5) und die `currencyID` der
  Steuersumme tragen den Code. BT-6 steht nur mit Umrechnung da (ADR-0027).
- **Die Schlussrechnung.** `rechnungsgenerator abschlaege` bricht ab, wenn die
  Abschlagsrechnungen in verschiedenen Währungen stehen
  (`ABSCHLAGSRECHNUNGEN_VERSCHIEDENE_WAEHRUNGEN`). Der Block nennt die
  Währung nicht; steht er nicht in Euro, erinnert ein Hinweis auf stderr an
  `waehrung:` in der Schlussrechnung.
- **Die Ablage.** `offene-abschlaege.py` meldet mit „Achtung“ eine
  Schlussrechnung, die einen Abschlag anderer Währung absetzt, und ein Storno
  in anderer Währung als die Rechnung, die es aufhebt.

## Warum

**Die Währung gehört zur Rechnung, nicht zum Betrag.** Jeder Betrag einer
Rechnung ist in ihrer Währung; es gibt keine Währung je Position und keine je
Abschlag. Deshalb tragen `Money` und `Price` keine: Sie bekämen eine Angabe,
die auf jeder Rechnung überall gleich wäre, und jede Rechnung mit ihnen
müsste sie vergleichen.

**In der Rechnungsdatei, ohne Vorgabe in den Stammdaten.** Die Währung
vereinbart der Rechnungssteller mit dem Kunden, wie das Skonto. Eine Vorgabe
in den Stammdaten landete still auf jeder Rechnung. In der Rechnungsdatei
wandert sie mit, weil der `rechnung`-Skill die letzte Rechnung desselben
Kunden als Vorlage nimmt.

**Unabhängig von der Sprache.** Die Sprache bestimmt die Schreibweise, die
Währung das Zeichen: `de-DE` in `USD` und `en-GB` in `EUR` sind beide
gültig. Eine an die Sprache gebundene Währung könnte die Rechnung an die
US-Tochter eines deutschen Kunden nicht schreiben.

**Gefragt wird nach S und nicht nach dem Steuerbetrag.** S ist die einzige
Kategorie mit einem Satz über null (`REGELSATZ_MIT_NULL`); eine Position über
0,00 machte die Rechnung sonst nur zufällig zulässig. Ein Befund für die
Rechnung und nicht je Position, denn der Grund ist die Währung. Warum die
Steuer in Fremdwährung einen Kurs braucht und welchen, steht in ADR-0027.

**Zeichen und Stellung in der Sprachdatei, die Währung als Platzhalter.**
Kotlin bestimmt die Währung, die Vorlage ihre Schreibweise, derselbe Schnitt
wie bei den Ziffern (ADR-0021). Die Währung ist eine einzelne Angabe und kommt
deshalb als Platzhalter (ADR-0017), einmal im Vorspann. Jeder Aufruf
`\betrag{…}` bleibt, wie er ist.

**$ und £ als Zeichen, ohne Zusatz.** `$` steht auch für andere Dollar, aber
der Empfänger einer Rechnung in US-Dollar erwartet das Zeichen, das er
kennt. Welcher Dollar gemeint ist, sagt das XML in BT-5.

**Die übrigen als Code.** Der Grund für $ und £ trägt hier weniger: Die
Rechnung geht auf Deutsch oder Englisch an einen Empfänger, dessen
Landeszeichen in diesen Sprachen nicht eingebürgert ist, und im
internationalen Geschäftsverkehr ist für diese Währungen der Code üblich. Er
ist auch dort eindeutig, wo sich zwei Währungen ein Zeichen teilen, wie `SEK`
und `NOK` das „kr“ (#479).

**Ein Zeichen für jede Währung des Designs, geprüft beim Laden.** Die
Sprachdatei schlägt das Zeichen mit `\csname` nach, und ein Name ohne
Definition ist dort `\relax`: Der Betrag stünde still ohne Zeichen da.
`Template.of` verlangt deshalb in jeder Sprachdatei ein `\zeichen…` für jede
Währung unter `waehrungen`.

**Ein Design ohne eine Währung bleibt brauchbar.** Kommt eine Währung dazu,
lehnt ein Design, das sie nicht nennt, nur die Rechnungen in ihr ab (#625).
Ein eigenes Design bleibt so für alle anderen Rechnungen gültig.

**Die Betragsspalten von `prag` wachsen mit dem Zeichen** (#480). Ein Code ist
gut 4 mm breiter als €. `prag` misst, um wie viel `\betrag{0}` in der Währung
der Rechnung breiter ist als in Euro, und gibt das den Spalten für
Einzelpreis, Rabatt und Gesamt dazu; ein schmaleres Zeichen wie $ oder £
lässt sie, wie sie sind. So hat ein Betrag in jeder Währung so viel Platz wie
in Euro. `helsinki` setzt die Beträge in Spalten, die mitwachsen.

**Die Schlussrechnung prüft nichts, `abschlaege` schon.** Die
Schlussrechnung liest ihre Abschlagsrechnungen nicht (ADR-0001), also kann
sie nicht wissen, in welcher Währung sie standen. Das Kommando liest sie und
ist die letzte Stelle, die es weiß; daher Abbruch und Hinweis dort. Dasselbe
gilt für das Storno und seine Ursprungsrechnung: Das sieht nur, wer die ganze
Ablage liest.

## Verworfen

- **Eine Währung in `Money` und `Price`.** Siehe oben.
- **Die Währung als Argument von `\betrag`**, `\betrag{USD}{8337.50}`. Der
  Code stünde an jedem Betrag, jede Vergleichsdatei änderte sich in jeder
  Zeile mit einem Betrag, und eine einzelne Angabe wäre plötzlich
  Wiederholtes.
- **`US$` oder der Code auch für $ und £.** Eindeutig, aber nicht das
  Zeichen, das der Empfänger erwartet, und in der Betragsspalte breiter.
- **Die Landeszeichen** (`zł`, `Kč`, `lei`, `kr`) für die übrigen. „kr“ bliebe
  doppelt, und nur BT-5 sagte, welche Krone gemeint ist.
- **Die Währung im Block von `abschlaege`.** Die Schlussrechnung trägt sie
  selbst; ein zweiter Eintrag bräuchte eine Regel, die beide vergleicht.
- **Eine Bankverbindung je Währung.** Eine Zahlung in USD oder GBP auf ein
  Euro-Konto funktioniert, kostet aber Umtausch. Ob die Stammdaten mehrere
  Konten tragen, ist eine eigene Frage; heute steht auf jeder Rechnung die
  Bankverbindung der Stammdaten.
- **Jedes Design muss jede Währung setzen.** Dann bräche jede neue Währung
  jedes eigene Design, auch für Rechnungen in Euro.
- **Eine Beispielrechnung je Währung und Design.** Siehe „Was die Tests
  halten“.
- **`HUF`, bis ein Anwendungsfall kommt** (#481). Ein Forint-Betrag ist
  sieben- bis achtstellig, und `prag` bräuchte breitere Spalten.

## Was die Tests halten

- **Zeichen und Stellung an echten Rechnungen**: Die englische
  Beispielrechnung steht in Pfund, die amerikanische und
  `dollar-auf-deutsch.yaml` in US-Dollar. Das Pflichtangaben-Netz prüft sie je
  Design; Englisch in Euro zeigen die Beispiele je Art.
- **Jede Währung mit einer Zeichenprobe** statt einer Beispielrechnung (#479):
  Je Design und Sprache setzt ein Lauf jede Währung mit einem positiven und
  einem negativen Betrag, gleich wie viele Währungen es gibt. `Spelling` nimmt
  das erwartete Zeichen aus Sprache und Währung. `design pruefen` setzt
  dieselbe Probe (`CurrencySample`) mit den Währungen des Designs (#664).
- **Ein eingebautes Design setzt jede Währung** (`DesignRulesTest`).

## Konsequenzen

- **Eine neue Währung** ist ein Eintrag in `Currency` und ein Zeichen in
  `Spelling`. Ein Design, das sie setzen soll, nennt sie unter `waehrungen`
  und hat in jeder Sprachdatei ein `\zeichen…`; für die eingebauten verlangt
  das der Test. Den Vertrag der Designs ändert sie nicht, sein Abdruck nennt
  nur die Regel `\zeichen<Code>` (#622, #663).
- **Ein neues Design** bringt je Sprachdatei ein Zeichen für jede Währung
  unter seinen `waehrungen` mit.

## Aus ADR-0026

Inhaltlich bleibt alles, was heute gilt. Weggefallen sind:

- **„Eine Fremdwährung nur ohne Umsatzsteuer“**, der Titel von ADR-0026 und
  der Abbruch ohne Ausnahme. ADR-0027 hat beides für Rechnung, Teilrechnung und
  Storno durch die Umrechnung ersetzt; der Grund, der Kurs, steht jetzt dort.
- **Die Umrechnung unter „Verworfen“**, als eigenes Vorhaben. Sie ist
  ADR-0027.
- **„Jede Sprachdatei jedes Designs kennt jede Währung“.** Seit #625 nur die
  Währungen unter `waehrungen`.
- Geschichte: die Pixelgleichheit nach #409 und #479 und die gelockerte
  Abnahme.

Entschieden in #409, ausgebaut in #479, #480 und #625.
