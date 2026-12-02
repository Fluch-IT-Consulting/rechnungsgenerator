# Der Rabatt mindert die Position, nicht den Einzelpreis

Löst ADR-0013 ab.

Eine Position kann einen Rabatt tragen, als Satz oder als Betrag:
`rabatt: 30` heißt 30 %, `rabatt-betrag: 200.00` heißt 200,00 €. Er mindert
den Positionsbetrag; der Einzelpreis bleibt so stehen, wie er vereinbart ist.
In der Sprache von EN 16931 ist das ein Abschlag auf Positionsebene (BG-27),
gerechnet in `CalculatedLine`:

- Basis (BT-137) = Menge × Einzelpreis, auf Cent gerundet;
- Rabattbetrag (BT-136) = Basis × Satz (BT-138), auf Cent gerundet, oder der
  feste Betrag in Richtung der Basis;
- Positionsbetrag (BT-131) = Basis − Rabattbetrag.

Je Position gilt genau eine Form (`RABATT_DOPPELT`). Zulässig ist ein Satz über
0 % bis einschließlich 100 % (`RABATT_AUSSERHALB_BEREICH`) und ein Betrag über
0,00 € bis höchstens zur Basis (`RABATT_BETRAG_AUSSERHALB_BEREICH`), auf jeder
Rechnungsart. Im Modell ist der Rabatt ein Typ, `Discount` mit `Rate` und
`Amount`.

Auf dem Blatt steht er in einer eigenen Spalte zwischen Einzelpreis und
Betrag, so wie er vereinbart wurde, „30 %“ oder „200,00 €“. Die Spalte gibt
es nur, wenn eine Position einen Rabatt hat; im Summenblock steht er nicht. Im
XML steht er als `SpecifiedTradeAllowanceCharge` mit Code 95 und ohne Text
(ADR-0034).

## Warum

**Abschlag auf die Position und nicht Preisnachlass.** EN 16931 kennt einen
zweiten Weg: Bruttopreis (BT-148) minus Preisnachlass (BT-147) ergibt den
Einzelpreis (BT-146), und mit dem wird gerechnet. Dann stünde in der Spalte
Einzelpreis der geminderte Preis, und der vereinbarte fände sich nirgends auf
dem Blatt. Beim Abschlag bleibt der Einzelpreis ehrlich, und man sieht, was
gemindert wurde. Auch 100 % lassen sich so ausdrücken: eine Leistung, die auf
der Rechnung steht, aber nichts kostet.

**Satz oder Betrag, weil beides vereinbart wird** (#233). Ein Rabatt heißt
nicht immer „30 %“, manchmal „auf diese Position 200 € weniger“. Beides ist
derselbe Abschlag, nur anders ausgedrückt.

**Auf dem Blatt steht, was vereinbart wurde.** Die Spalte zeigt den Satz oder
den Betrag, nicht stets den Rabattbetrag: Sonst stünde der vereinbarte Satz
nirgends mehr, und das ist der Kern dieser Entscheidung.

**Das Netto ist die Differenz.** Basis × (1 − Satz) gerundet ergäbe mit dem
gerundeten Rabattbetrag nicht immer die Basis: 50 % von 10,05 € sind 5,025 €,
beides gerundet 5,03 €, zusammen 10,06 €. `HALF_UP` rundet weg von der Null,
deshalb hebt ein Storno mit negativer Menge (ADR-0006) auch den Rabatt auf den
Cent genau auf.

**Das Vorzeichen trägt die Basis, nicht die Datei.** Der Satz bringt seines
mit: −200 € × 30 % sind −60 €. Ein fester Betrag tut das nicht und machte,
naiv abgezogen, aus einem Storno über −200 € eines über −250 €. Er steht
deshalb positiv in der Datei und wirkt in Richtung der Position, und auf dem
Blatt steht er ohne Vorzeichen; das trägt die Menge. So bleibt die Regel für
ein Storno, wie sie ist (ADR-0006): Positionen übernehmen, vor die Menge ein
Minus, sonst nichts ändern. Bei Menge 0 ist die Basis 0,00 €, und jeder Betrag
bricht ab.

**Ein Typ statt zweier Felder.** Die beiden YAML-Schlüssel sind private
Eigenschaften von `LineItem`; nach draußen geht `discount: Discount?`.
Berechnung, Regeln, Renderer, `CiiWriter` und das Pflichtangaben-Netz
entscheiden in einem `when` ohne `else`. Ob beide Schlüssel gesetzt sind,
kann der Typ nicht sagen, weil er nur einen Rabatt trägt; das fragt
`LineItem.hasBothDiscounts`, und `RABATT_DOPPELT` bricht ab, bevor ein Vorrang
sichtbar würde.

**Die Spalte ist ein Schalter, die Vorlage setzt sie.** Der Renderer liefert
den Rabatt als siebtes Argument von `\positionszeile`, leer ohne Rabatt, und
den Platzhalter `RABATTSPALTE`, leer oder nicht. Ob und wie die Spalte
dasteht, entscheidet die Vorlage mit `\ifblank` (ADR-0042), wie beim Logo
(ADR-0012).

**Der Schalter ist keine Pflicht** (#248). Ein Schalter sagt der Vorlage
nicht, *was* dasteht, sondern *ob* sie ein Mittel einsetzt; eine Vorlage ohne
dieses Mittel braucht ihn nicht. Dass ein Design keinen Betrag zeigt, der
nicht Menge × Einzelpreis ist, ohne Grund, prüft das Pflichtangaben-Netz
(ADR-0039): Hat eine Position einen Rabatt, steht die Rabattspalte da, und
jeder Rabatt steht so da, wie er vereinbart ist. Ohne Rabatt darf ein Design
die Spalte setzen und ihre Zellen leer lassen (#687). Die Beschriftung der
Spalte nennt ein Design unter `pruefung` in seiner `design.yaml`.

## Verworfen

- **Preisnachlass auf den Einzelpreis (BT-147/148).** Siehe oben.
- **Stets den Rabattbetrag in der Spalte**, auch bei einem Satz. Siehe oben.
- **Zwei Abschläge auf einer Position.** BG-27 wäre wiederholbar, aber das
  brauchte eine Reihenfolge und einen Grund je Abschlag (BR-42), und die
  Spalte trüge zwei Werte.
- **Eine Zeile „Rabatt“ im Summenblock.** Sie sähe aus wie ein Abschlag auf
  die ganze Rechnung (BG-20), und der ist ein anderes Ding: Er mindert die
  Bemessungsgrundlage je Steuersatz und bräuchte eine eigene Aufteilung.
- **Ein Grund als Freitext** (BT-139). BR-42 verlangt Grund oder Code, und ein
  Text müsste nach BR-CO-07 dasselbe sagen wie Code 95.
- **Ein Rabatt von 0 %** als zulässiger Wert. Er schaltete die Spalte ein,
  ohne etwas zu mindern.
- **`RABATTSPALTE` als Pflicht-Platzhalter.** Siehe oben.

## Konsequenzen

- **`discountAmount` ist ohne Rabatt `null`**, nicht null Euro: Das XML trägt
  einen Abschlag nur, wenn es einen gibt.
- **Jede Vorlage kennt `\positionszeile` mit sieben Argumenten.**
- **Der Rabatt ist keine Entgeltminderung nach §17 UStG.** Er steht auf der
  Rechnung und ist im Entgelt schon berücksichtigt; ADR-0006 lässt nur die
  nachträgliche Minderung draußen. §14 Abs. 4 Nr. 7 verlangt ihn nicht, das
  Netz prüft die Spalte trotzdem.
- **Eine Rechnung kann 0 € ergeben**, wenn jede Position 100 % trägt. Auf
  Rechnung und Teilrechnung ist das ein Hinweis (`GESAMTBETRAG_NULL`), denn
  meist steht dahinter ein Rabatt von 100 statt 10; die übrigen Arten brechen
  an ihren eigenen Regeln zum Betrag ab (#214).

## Aus ADR-0013

Inhaltlich bleibt alles, was heute gilt; die beiden Nachträge stehen jetzt im
Text. Weggefallen sind:

- **„Ein fester Rabattbetrag“ unter „Verworfen“.** Seit #233 gibt es ihn.
- **„`RABATTSPALTE` ist Pflicht für jede Vorlage“.** Seit #248 nicht mehr.
- **`Discount` „in `values`“**: Der Typ liegt in `core.model`.
- Geschichte: der „spätere ZUGFeRD-Export“, das Satzbild ohne Rabatt vor
  #213, `CalculatedLine` seit #172 und der `PflichtangabenTest`, heute
  `MandatoryDetails`.

Entschieden in #213, ausgebaut in #233 und #248.
