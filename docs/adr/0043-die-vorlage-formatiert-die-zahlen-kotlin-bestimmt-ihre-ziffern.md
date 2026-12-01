# Die Vorlage formatiert die Zahlen, Kotlin bestimmt ihre Ziffern

Löst ADR-0021 ab.

Beträge, Einzelpreise, Mengen und Prozentsätze kommen als Makroaufruf mit der
Zahl in kanonischer Form ins Design: `\betrag{8337.50}`, `\prozent{19}`,
`\menge{86.5}`. Kanonisch heißt: Punkt als Dezimalzeichen, keine Gruppierung,
kein Exponent, `-` für negative Werte, also das, was
`BigDecimal.toPlainString()` liefert. Das Design entscheidet mit siunitx über
Dezimalzeichen, Tausendertrenner, Minuszeichen, Währungs- und Prozentzeichen
und den Abstand davor.

Die Grenze läuft zwischen den Ziffern und ihrer Schreibweise:

- **Welche Ziffern dastehen, entscheidet Kotlin** (`Numbers`). `Money` mit
  genau zwei Nachkommastellen, `Price` mit mindestens zwei und allen, die der
  Wert trägt (#330), Menge und Satz ohne überflüssige Nullen. Das Design zeigt
  jede Ziffer, die es bekommt, und keine weitere.
- **Wie sie aussehen, entscheidet das Design**, verteilt auf drei Dateien:
  - **die Grundlage** (ADR-0022): die Einstellungen von siunitx, ohne die
    eine Zahl still falsch dastünde, für jedes Design gleich;
  - **die Sprachdatei** (ADR-0037): was an der Sprache hängt, also
    Dezimalzeichen, Tausendertrenner, Stellung und Abstand des
    Währungszeichens, samt `\betrag`, `\eurobetrag` und `\prozent`;
  - **die Vorlage**: was an keiner Sprache hängt, ab wie vielen Stellen
    gruppiert wird und `\menge`.

Daten schreibt dagegen Kotlin, in `DateFormat` je Sprache: Ob ein Zeitraum
„Juli 2026“ heißt oder zwei Daten nennt, ist eine Entscheidung nach §31
Abs. 4 UStDV und kein Satzbild.

## Warum

**Die Schreibweise einer Zahl ist Satzbild** (ADR-0042). Wo das € steht,
welcher Abstand davor und wie gruppiert wird, entscheidet ein Design. Ein
Design mit „EUR“, mit dem Zeichen vor der Zahl oder mit einem schmalen
Tausendertrenner soll dafür nicht am Renderer bauen müssen.

**Die Ziffern sind es nicht.** Dass ein Einzelpreis von 0,00001 € nicht als
0,00 € auf dem Blatt steht, ist die Zusage, dass sich eine Rechnung
nachrechnen lässt (#14, #330). Sie hängt an `Money` und `Price`, und die
kennt nur Kotlin. Deshalb füllt Kotlin auch die Nachkommastellen auf: `0.50`
und nicht `0.5` mit `minimum-decimal-digits = 2` im Design. Beträge und
Einzelpreise teilen sich ein Makro, und das Design könnte sie nicht
auseinanderhalten.

**Die Grundlage hält, was still falsch wäre.** Nachgemessen am 25.09.2026 mit
siunitx 3.5.6, LuaLaTeX und TeX Gyre Heros passen die Vorgaben von siunitx
nicht:

| Einstellung | Vorgabe | ergibt | deshalb |
|---|---|---|---|
| `mode` | `math` | Ziffern aus der Mathematikschrift | `text` |
| `group-digits` | `all` | `0,335.0` für `0.3350` | `integer` |
| `reset-text-series` | `true` | `\textbf{\betrag{…}}` nicht fett | `false`, ebenso `-shape` und `-family` |
| `round-mode` | `none` | richtig, steht trotzdem da | `none`: Beim Setzen wird nie gerundet (#14) |

Schrift und Fettdruck der Ziffern sieht das Pflichtangaben-Netz nicht, denn
`pdftotext` liest mit den Vorgaben zeichengleich dasselbe (#355). Deshalb
stehen diese Zeilen in der Grundlage und nicht in jedem Design, und ein Design
kann sie nicht vergessen.

**Die Schreibweise wählt jedes Design selbst.** Dezimalzeichen,
Tausendertrenner und ab wie vielen Stellen gruppiert wird (`group-minimum-digits`
ist für vierstellige Zahlen nötig, die Vorgabe 5 setzt `8337,50` ohne
Punkt) sind Satzbild und keine stille Falle: Das Netz liest sie zurück.

**Ein Zeichen vor der Zahl setzt die Sprachdatei selbst.** siunitx setzt
kein Zeichen vor die Zahl. Die englische Sprachdatei trennt deshalb in
`\betrag` das Vorzeichen ab und setzt `−€200.00`, mit `\textminus` wie
siunitx (#320). Kotlin liefert nie ein Plus.

**Dass siunitx nicht rundet, schützt nicht allein.** Auch
ein `\betrag`, das eine fertige Zeichenkette bekäme, könnte Unfug damit
treiben. Schützen kann nur ein Netz am fertigen PDF: `MandatoryDetails`
erwartet jede Zahl aus der gerechneten Rechnung, formatiert in `Spelling` in
jeder Schreibweise, die ein Design wählen darf, und liest sie am Blatt
zurück (ADR-0039). Es läuft für die eingebauten Designs im Build und für ein
eigenes bei jedem `erzeuge` (ADR-0036).

## Verworfen

- **Kotlin formatiert, die Vorlage setzt nur das Zeichen dahinter**
  (`\betrag{8.337,50}`). Auch Dezimalzeichen und Tausendertrenner sind
  Satzbild. Als sicherer galt das nur, weil ein Makro mehr Mühe hätte, eine
  fertige Zeichenkette zu verderben; das ist ein Unterschied im Aufwand und
  kein Schutz.
- **Ein eigenes Makro statt siunitx.** Gruppieren in TeX von Hand ist ein
  Zahlenparser, den niemand sonst benutzt. siunitx gehört zu TeX Live
  (`collection-mathscience`) und steckt in `mactex-no-gui`, das die
  Homebrew-Formel nennt.
- **`mode = match`.** Gerät eine Zahl in den Mathematikmodus, kämen ihre
  Ziffern aus der Mathematikschrift und nicht aus der des Designs.
- **Das Währungszeichen als Einheit von siunitx** (`\qty{8337.50}{€}`). Das
  brächte eigene Vorgaben für Abstand und Schrift der Einheit mit, die
  ebenfalls festzulegen wären, für nichts, was `\num{#1}~€` nicht auch leistet.
- **Nackte Zahlen in die Makros der Tabelle**, `\nettozeile{8337.50}`. Die
  Rabattspalte trägt mal einen Satz, mal einen Betrag, und in den fachlichen
  Sätzen stehen Zahlen mitten im Text. Beides braucht den Makroaufruf aus
  Kotlin, und eine Regel für alle Zahlen ist einfacher als zwei.
- **Das ganze `\sisetup` in der Grundlage.** Dann wählte nicht mehr das Design
  seine Schreibweise. In die Grundlage gehört nur, was in einem anderen Design
  falsch wäre, nicht was nur anders wäre (ADR-0022).

## Konsequenzen

- **Kotlin übergibt `toPlainString()`, nie `toString()`.** Nach
  `stripTrailingZeros` wird aus `1000` ein `1E+3`, und siunitx setzte daraus
  1 × 10³.
- **`\%` und jedes Währungszeichen schreibt allein das Design.** Die Zahlen
  gehen als `\betrag`, `\eurobetrag`, `\prozent` und `\menge` durch
  `TemplateMacro`, auch innerhalb der fachlichen Sätze.
- **Ein neues Design** setzt in jeder Sprachdatei die Zeilen der
  Schreibweise und definiert die Makros; die Grundlage bringt den Rest mit.
- **Eine Beispieldatei trägt die Zahlen, die die Beispiele je Art nicht
  haben**, `schreibweise-der-zahlen.yaml`, darunter einen Einzelpreis mit
  mehr als zwei Nachkommastellen.
- **Ausrichtung am Dezimalkomma ist möglich, aber nicht umsonst.** Eine
  `S`-Spalte von siunitx richtet nur Zahlen aus, die sie selbst liest; ein
  Makroaufruf in der Zelle ist für sie Text. Wer die Ausrichtung will, steht
  vor der Frage der nackten Zahlen noch einmal.

## Aus ADR-0021

Inhaltlich bleibt alles, was heute gilt; die beiden Nachträge stehen jetzt im
Text. Weggefallen sind:

- **„Wer ein Design baut, übernimmt den ganzen `\sisetup`-Block“** und
  „ein gemeinsames `\sisetup` für alle Designs“ unter „Verworfen“. Seit #355
  steht der Teil gegen stille Fehler in der Grundlage.
- **`GermanFormat`**, das heute `DateFormat` heißt, und der
  `PflichtangabenTest`, heute `MandatoryDetails` im Produktionscode.
- Geschichte: die Pixelgleichheit beim Umbau in #353.

Entschieden in #353, ausgebaut in #320, #330, #355 und #377.
