# Das Protokoll von LuaLaTeX entscheidet, ob das PDF vollständig ist

Löst ADR-0020 ab, zusammen mit ADR-0039, das den Umbruch übernimmt.

LuaLaTeX endet mit Exitcode 0, auch wenn Inhalt fehlt. `LatexCompiler` liest
deshalb das Protokoll des letzten Laufs und unterscheidet zwei Fälle:

- **Was fehlt, bricht ab.** Kein PDF kommt ans Ziel, auch kein gültiges
  PDF/A:
  - **`Overfull \vbox`**: Inhalt ist unten vom Blatt gefallen. Die Meldung
    nennt die Zeile aus dem Protokoll.
  - **`Missing character: There is no … in font …`**: Die Schrift hat ein
    Zeichen nicht, und LuaLaTeX hat es weggelassen. Die Meldung nennt jedes
    fehlende Zeichen einmal, mit Codepunkt, je Schrift (#487).
- **Was nur das Satzbild trifft, ist ein Hinweis.** Das PDF entsteht, und
  `erzeuge` meldet nach dem Ergebnis:
  - **`Overfull \hbox`**: Eine Zeile ragt über ihren Rand oder ihre Spalte,
    mit jeder Fundstelle und dem Weg zur `.tex` (#480).
  - **Der letzte Lauf verlangt noch einen.** `LatexCompiler` setzt, bis das
    Protokoll keinen weiteren verlangt, höchstens dreimal; verlangt auch der
    dritte noch einen, stehen Spaltenbreiten oder Seitenzahlen eines früheren
    Laufs im PDF (#493).

Das greift für jedes Design, auch ein eigenes, und für das Logo, ohne dass
die Vorlage etwas davon weiß.

## Warum

**Ein PDF ohne seinen Inhalt darf nicht entstehen.** In #318 ergab eine
Rechnung mit 40 Positionen ein gültiges PDF/A, dem zwölf Positionen fehlten,
und der Gesamtbetrag zählte sie trotzdem. In #487 fehlten einem gültigen
PDF/A Name und Ort eines bulgarischen Kunden, weil TeX Gyre Heros kein
Kyrillisch hat: eine fehlende Pflichtangabe nach §14 Abs. 4 Nr. 1 UStG. Kein
Prüfer sah etwas, denn beide PDFs waren technisch einwandfrei; LuaLaTeX
schrieb nur eine Zeile ins Protokoll.

**Das Protokoll sieht jede Rechnung.** Das Pflichtangaben-Netz prüft für die
eingebauten Designs nur die Beispiele (ADR-0039). Eine Tabellenzeile bricht
nicht innerhalb einer Zelle, und eine Position mit einer Beschreibung über
eine halbe Seite fiele auch nach dem Umbruch still vom Blatt. Das Netz im
Protokoll bleibt deshalb, auch wo ein anderes dasselbe fängt.

**Ein Hinweis, wo nichts fehlt.** Was über den Rand steht, ist im PDF, in
einer Tabelle mit fester Spalte aber womöglich über der Spalte daneben, wie
ein Betrag mit Währungscode in `prag` (#480). Weil die Silbentrennung aus
ist, kann auch ein langer Name aus den Eingabedaten eine Zeile überschreiten,
ohne dass das Blatt falsch wird. Ebenso steht beim fehlenden weiteren Lauf
der Inhalt vollständig da; falsch sein kann nur das Satzbild. Ein Abbruch
verhinderte eine richtige Rechnung, ein Schweigen verbärge ein schiefes Blatt.

**Nach dem Ergebnis**, damit ein Hinweis nicht wie ein Fehler wirkt, und mit
dem Weg zur `.tex`, damit man die Stelle findet: Sie liegt unter
`--arbeitsdateien-behalten`.

**Die Beispiele bekommen keinen Hinweis.** Das Pflichtangaben-Netz verlangt
es von jeder Beispieldatei: Ein Hinweis dort hieße, ein eingebautes Design
setzt schief.

## Verworfen

- **Der Abbruch bei `Overfull \vbox` nur bis zum Umbruch der Positionen.**
  Danach geschähe derselbe Verlust wieder still, bei einer anderen Eingabe.
- **`Overfull \hbox` oder einen fehlenden Lauf als Abbruch.** Siehe oben.
- **`\tracinglostchars=3` in der Grundlage.** LuaLaTeX bräche zwar beim
  ersten fehlenden Zeichen ab, aber die einzige `!`-Zeile hieße „Fatal error
  occurred, no output PDF file produced!“. Die Meldung nennte weder das
  Zeichen noch die Schrift, und nur das erste.

## Konsequenzen

- **Ein Kunde mit einem Zeichen, das die Schrift nicht hat**, bekommt keine
  Rechnung in diesem Design. Die Meldung sagt, welches Zeichen in welcher
  Schrift fehlt; abhelfen kann ein anderes Design oder eine andere Schrift.
- **Eine Wendung, die `LatexCompiler` nicht kennt**, verlangt keinen
  weiteren Lauf: Die Pakete sagen es verschieden, `lastpage` „Rerun to get“,
  `longtable` „Rerun LaTeX“. Ein neues Paket, das mehrere Läufe braucht,
  bringt seine Wendung mit.

## Aus ADR-0020

Inhaltlich bleibt alles. Neu ist nur der Zuschnitt: ADR-0020 hielt das
Protokoll im Kopf als Netz neben dem Umbruch und ergänzte es in drei
Nachträgen; hier steht es für sich.

Entschieden in #318, ausgebaut in #480, #487 und #493.
