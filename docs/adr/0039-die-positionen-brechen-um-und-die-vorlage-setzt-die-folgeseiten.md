# Die Positionen brechen um, und die Vorlage setzt die Folgeseiten

Löst ADR-0020 ab, zusammen mit ADR-0040, das das Protokoll von LuaLaTeX
übernimmt.

Passen die Positionen nicht auf eine Seite, bricht die Tabelle um, und die
Vorlage des Designs entscheidet, wie eine Folgeseite aussieht. Der Renderer
liefert dieselben Werte und Makroaufrufe wie für eine Seite; ob eine Rechnung
eine, zwei oder fünf Seiten hat, erfährt er nicht.

Was auf jeder Seite gilt, gilt für jedes Design:

- **Folgeseiten tragen einen kurzen Kopf** mit Rechnungsnummer, Datum und
  „Seite 2 von 3“, keinen vollen Briefkopf. Der **Fuß des Briefbogens**,
  Anschrift, Registernummer, USt-IdNr. und Bankverbindung, steht auf jeder
  Seite.
- **Der Spaltenkopf der Positionen wiederholt sich** auf jeder Seite.
- **Am Seitenende steht „Fortsetzung auf der nächsten Seite“**, kein Übertrag.
- **Der Summenblock hängt an den letzten Positionszeilen**; ein Summenblock
  ohne eine Position darüber steht nie allein. Pflichtsatz, Skonto und
  Bankverbindung dürfen auf die nächste Seite rutschen.
- **Schlusssatz, Gruß und Name bleiben beisammen** und rutschen nur
  gemeinsam. Ein Design ohne Gruß hängt den Schlusssatz an den Satz davor,
  in `prag` an den Satz zum Zahlungsziel, beim Storno an den Pflichtsatz.
- **Kein fachlicher Satz unter den Summen bricht über zwei Seiten**:
  Pflichtsatz, der Satz zum Zahlungsziel, Skonto, der Satz zum ausgeglichenen
  Restbetrag und jeder Hinweis auf eine Steuerbefreiung. Zwischen zwei Sätzen darf die
  Seite brechen, in einem nicht.
- **Eine einseitige Rechnung** hat keine Seitenzahl und keinen
  Fortsetzungshinweis.

Was jedes Design dafür gleich setzen muss, steht in der Grundlage
(ADR-0022): `\ungeteilt` für einen Absatz, der nicht bricht,
`\wennweitereseite` für das, was nur vor einer weiteren Seite steht, und
`longtable` mit einem Block für die ganze Rechnung, damit die Spalten auf jeder
Seite gleich breit sind. Kopf und Fuß, Spaltenkopf und Abstände setzt jede
Vorlage selbst, heute mit `xltabular` und `fancyhdr`.

## Warum

**Der Befund aus #318.** Eine Rechnung mit 40 Positionen ergab ein gültiges
PDF/A-1b mit Exitcode 0: auf Seite 2 die Tabelle, die unten aus dem Blatt
lief, auf Seite 3 allein der Summenblock. Zwölf Positionen fehlten, und der
Gesamtbetrag zählte sie trotzdem. `tabularx` bricht nicht um, sie wandert als
Ganzes auf die nächste Seite und läuft dort über. Dass so etwas nie mehr still
geschieht, hält ADR-0040.

**Der Umbruch ist Satz und gehört in die Vorlage (ADR-0017).** Kopf und Fuß
der Folgeseiten, der wiederholte Spaltenkopf, der Fortsetzungshinweis, der
Zusammenhalt: Nichts davon hängt an der Rechnungsart, alles ist Ort,
Beschriftung und Abstand. Deshalb hat das Vokabular aus `TemplateValue` und
`TemplateMacro` dafür kein Wort. Die Positionen kommen als Folge von
`\positionszeile`, und wo die Seite bricht, weiß LaTeX.

**Eine lose Seite gehört erkennbar zu einer Rechnung.** Kopf und Fuß machen
eine Seite 2, die jemand allein in der Hand hält, einer Rechnung und einem
Rechnungssteller zuordenbar. Der volle Briefkopf nähme dafür ein Drittel
jeder Folgeseite.

**Kein Übertrag, weil beide Wege ihn ausschließen.** Ein Übertrag ist eine
Summe, und Geld rechnet nur Kotlin, nie die Vorlage (ADR-0021). Der Renderer
weiß nicht, wo die Seite bricht, und erführe es nur, wenn der Satz zweimal
liefe und zurückmeldete. Fachlich fehlt nichts: §14 UStG verlangt das
Entgelt, keine Zwischensumme je Blatt.

**Der Summenblock braucht eine Position über sich**, damit nie wieder Zahlen
ohne das dastehen, was sie summieren. Mehr zusammenzuhalten, Summen samt
Pflichtsatz, Gruß und Bank, machte den Block so groß, dass er oft eine
halbleere Seite davor erzwänge.

**Zusammengehalten wird mit Umbruchstrafen, nicht mit einer Box.** Strafen
nehmen keinen Raum ein, und die einseitige Rechnung bleibt, wie sie ist.
Gemessen wurde, was ohne sie geschah: ein Gruß allein über dem Namen auf
Seite 3, in `prag` der Schlusssatz allein, und die zweite Zeile eines
Pflichtsatzes oder Befreiungsgrunds ohne die erste (#318, #335).

**Zusammenhalt und Satzabstand sind getrennt** (#335). `\hinweisabsatz` setzt
die eigenen Sätze des Programms mit dem breiten Abstand nach einem Satzende;
den bekommt ein Befreiungsgrund aus den Eingabedaten nicht (#143). Den
Zusammenhalt trägt deshalb `\ungeteilt` für sich, und es benutzen
`\hinweisabsatz`, der Schlusssatz und `\steuerhinweis`. Jeder Hinweis auf eine
Steuerbefreiung ist ein eigener Makroaufruf (`TemplateMacro.STEUERHINWEIS`),
damit die Vorlage je Satz entscheidet.

**Die einseitige Rechnung bleibt ohne Seitenzahl.** „Seite 1 von 1“ sagt
nichts. Ob es Folgeseiten gibt, weiß nur die Vorlage, aus der Seitenzahl des
Satzes (`lastpage`), ohne einen Schalter aus Kotlin.

## Was das Netz prüft

Das Pflichtangaben-Netz, `MandatoryDetails` in `pdf.sheet`, prüft die Liste
oben an jeder mehrseitigen Rechnung: für die eingebauten Designs an den
Beispielen im Build, für ein eigenes bei jedem `erzeuge` (ADR-0036).

- **Auf jeder Seite** den ganzen Fuß, vom Register nur die Nummer: Das
  Registergericht heißt meist wie ein Ort und stünde schon mit der Anschrift
  da. Auf jeder Seite vor der letzten den Fortsetzungshinweis, auf der
  letzten keinen.
- **Auf jeder Folgeseite** Seitenzahl, Rechnungsnummer und Datum, auf jeder
  Seite mit Positionen den Spaltenkopf.
- **Auf der Seite der letzten Position** den Gesamtbetrag; Schlusssatz,
  Gruß und Name auf einer Seite.
- **Jeden fachlichen Satz ganz auf einer Seite**: Befreiungsgrund samt dem
  Entgelt, mit dem sein Satz beginnt, Pflichtsatz, den Satz zum Zahlungsziel,
  Skonto mit allen Stufen und den Satz zum ausgeglichenen Restbetrag.
- **Die Seitenzahl jeder Beispieldatei** steht je Design in
  `PflichtangabenRun.designs`, nachgemessen und nicht hergeleitet; jede
  andere hat eine Seite. So fällt auch eine gewöhnliche Rechnung auf, die
  still auf zwei Seiten wüchse. Ändert sich das Satzbild, wird die Zahl neu
  gemessen wie eine Vergleichsdatei neu erzeugt: erst nachsehen, ob die
  Änderung gewollt ist.

Dafür gibt es drei Beispieldateien: `viele-positionen.yaml` für Umbruch, Kopf
und Fuß, `schluss-an-der-seitengrenze.yaml` und
`befreiungsgrund-an-der-seitengrenze.yaml`. Die beiden letzten füllen die
zweite Seite so weit, dass sie ohne Zusammenhalt mitten im Schluss oder im
Befreiungsgrund bräche. Die Grenze ist nachgemessen und wandert mit dem
Satzbild; die Prüfung bleibt dann richtig, trifft den Fall aber nicht mehr.

## Verworfen

- **Ein Übertrag**, in LaTeX gerechnet oder aus Kotlin. Siehe oben.
- **Der volle Briefkopf auf jeder Seite.** Siehe oben.
- **Nur die Seitenzahl auf Folgeseiten.** Eine lose Seite 2 gehörte zu keiner
  Rechnung.
- **Summen mit allem darunter als Einheit.** Ein zu großer Block.
- **Ein Platzhalter `SEITENZAHL` oder ein Schalter „mehrseitig“ aus Kotlin.**
  Der Renderer weiß nicht, wie viele Seiten der Satz ergibt.
- **Die Hinweise auf eine Steuerbefreiung in `\hinweisabsatz`.** Sie bekämen
  den Satzabstand der eigenen Sätze.
- **Eine Beispieldatei an der Seitengrenze je Satz**, etwa für Skonto oder
  Pflichtsatz. Sie prüfte dasselbe Makro `\ungeteilt` noch einmal und
  wanderte mit jeder Änderung am Satzbild. Das Netz prüft die Sätze trotzdem
  an jeder mehrseitigen Rechnung.

## Konsequenzen

- **Ein neues Design** setzt die Folgeseiten selbst; die Liste oben ist die
  Checkliste, und das Netz prüft sie. Unter `pruefung` in seiner
  `design.yaml` nennt es die Wörter, an denen das Netz Seitenzahl,
  Fortsetzungshinweis und Spaltenkopf erkennt, und ob der Satz zum
  Zahlungsziel vor dem Schlusssatz steht (ADR-0036).
- **Die Seitenzahlen der Beispiele** sind eine weitere Vergleichsgröße, die
  mit dem Satzbild neu gemessen wird.

## Aus ADR-0020

Inhaltlich bleibt alles, was heute gilt. Weggefallen ist Geschichte: der
Umbau von `tabularx` auf eine umbrechende Tabelle, der Fuß hinter `\vfill`,
die Pixelgleichheit nach #335. Das Lesen des Protokolls steht jetzt in
ADR-0040.

Entschieden in #318, ausgebaut in #335, #337 und #342.
