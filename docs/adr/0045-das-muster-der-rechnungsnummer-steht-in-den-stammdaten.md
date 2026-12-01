# Das Muster der Rechnungsnummer steht in den Stammdaten

Löst ADR-0005 ab.

Die Stammdaten dürfen einen regulären Ausdruck tragen, dem jede
Rechnungsnummer genügen muss:

```yaml
rechnungsnummer-muster: '^R\d{2}-\d{3}$'
```

Ohne diesen Eintrag wird die Form nicht geprüft. Beim Einlesen wird nur
geprüft, ob der Ausdruck übersetzbar ist (`InvoiceNumberPattern`). Ob eine
Nummer passt, prüfen die Regeln in `InvoiceNumberRules` (ADR-0004), und jeder
Verstoß bricht ab. Unabhängig vom Muster gilt für jede Rechnung:

- **Die Nummer ist nicht leer.** Das bricht schon beim Einlesen ab, wie jeder
  leere Wert (#504, #514).
- **Sie trägt keinen Leerraum am Rand** (`RECHNUNGSNUMMER_MIT_LEERRAUM`).
- **Von ihr bleibt ein Jobname übrig** (`RECHNUNGSNUMMER_OHNE_DATEINAMEN`),
  siehe unten.
- **Sie passt zum Muster, wenn es eines gibt** (`RECHNUNGSNUMMER_PASST_NICHT`).

Geprüft wird nur die Nummer der Rechnung selbst, nie die der abgesetzten
Abschläge.

Aus der Nummer entsteht der Jobname für LuaLaTeX, `fileBaseName`: Rechnungsart
und Nummer, etwa `Abschlagsrechnung-R26-009`, mit `-` statt jedes Zeichens
außer Buchstaben A–Z, Ziffern, Punkt, Unterstrich und Bindestrich. Das PDF
heißt dagegen wie die Rechnungsdatei (ADR-0018).

## Warum

**Welche Nummern gültig sind, weiß nur der Rechnungssteller.** Der Generator
soll so viel wie möglich prüfen; ein Zahlendreher in einer Kennung fällt sonst
erst auf, wenn es zu spät ist. Aber UStAE 14.5 Abs. 10 erlaubt Zahlen- und
Buchstabenreihen, auch gemischt, und verlangt keine lückenlose Abfolge; Abs. 11
überlässt ihm, wie viele Nummernkreise er bildet. `R26-009` ist ein Format
unter vielen, und ein fest eingebautes Schema schriebe das eigene allen vor.

**Ein regulärer Ausdruck und keine eigene Sprache.** Ihn kann jeder
nachschlagen, und er trägt seine Alternativen selbst: `^(R|G)\d{2}-\d{3}$` für
zwei Nummernkreise. Gezählt wird nicht mit ihm, sondern im Vergabeskript in
der Ablage (ADR-0031).

**Prüfbar ist allein die Form.** Die Einmaligkeit (§14 Abs. 4 Satz 1 Nr. 4
UStG) ist eine Eigenschaft aller Rechnungen zusammen, und beim Erzeugen sieht
der Generator eine einzige Datei (ADR-0001). Sie liegt beim Vergabeskript und
bei dem, der die Datei schreibt.

**In den Regeln, nicht im Serialisierer.** Ob eine Nummer gültig ist, hängt an
zwei Dateien, der Rechnung und den Stammdaten. Der Serialisierer sieht immer
nur eine; die Regeln sehen beide.

**Ein Abbruch und kein Hinweis.** Das Muster hat der Rechnungssteller selbst
eingetragen; was ihm widerspricht, ist ein Tippfehler oder ein Schemawechsel.
Beides will man sehen, und Dauerhinweise führen dazu, dass auch die wichtigen
überlesen werden.

**Kein Leerraum am Rand, weil andere Dateien auf die Nummer verweisen.** Die
Schlussrechnung nennt sie unter `abschlaege`, das Storno unter `storniert`, und
verglichen wird Zeichen für Zeichen (#53). Ein gequotetes `' R26-009'` ließe
den Verweis still ins Leere gehen.

**Der Jobname ist nicht beliebig.** pdfx bildet aus ihm die
`xmpMM:DocumentID` im XMP, als MD5-Summe über `\jobname.pdf`. Nachgemessen am
23.09.2026 mit TeX Live 2026: Dieselbe Rechnung unter drei Jobnamen
unterscheidet sich in genau diesen 36 Bytes und sonst in keinem; ein Test in
`ToolchainIntegrationTest` hält das fest. Mit Art und Nummer ist die
DocumentID je Rechnung verschieden, und dieselbe Rechnungsdatei ergibt
dasselbe PDF. Eine Nummer, von der kein Jobname übrig bleibt, etwa `"///"`,
ergäbe keine `.tex` und keine DocumentID; sie bricht deshalb schon unter den
Regeln ab und nicht erst beim Satz (#150).

**Die Nummern der Abschläge bleiben ungeprüft.** Sie stammen aus früheren
Rechnungen, womöglich aus der Zeit vor einem Wechsel des Musters. Gegen das
heutige Muster geprüft, hielte eine korrekte alte Nummer die Schlussrechnung
auf. Das Muster beschreibt, was der Rechnungssteller heute ausstellt.

## Verworfen

- **Ein Schema mit Platzhaltern** wie `R{JJ}-{NNN}`. Es liest sich besser und
  könnte das Jahr gegen das Rechnungsdatum prüfen. Genau das lehnte aber eine
  richtige Rechnung ab, die vom 31.12., die erst am 2.1. geschrieben wird.
  Gezählt wird ohnehin im Vergabeskript (ADR-0031).
- **Ein Wert-Typ mit fest eingebautem Schema**, nach dem Vorbild von `Iban`.
  Er schriebe das eigene Format allen vor.
- **Ein austauschbarer Nummernkreis als Interface mit Factory.** Mit einem
  einzigen Schema wäre das eine vermutete Naht mit einem einzigen Adapter. Die
  Austauschbarkeit liegt beim Rechnungssteller und gehört in die Stammdaten.
- **Eine Liste von Mustern** für mehrere Nummernkreise. Der Ausdruck trägt
  seine Alternativen selbst.
- **Nur ein Hinweis statt Abbruch.** Siehe oben.
- **Ein fester Jobname** wie `rechnung`. Alle Rechnungen trügen dieselbe
  DocumentID, und jedes schon erzeugte PDF sähe beim nächsten Lauf anders
  aus.
- **Ein fester Jobname und die DocumentID selbst gesetzt**, aus Art und
  Nummer. Das ginge nur über `\xmp@docid`, ein internes Makro von pdfx ohne
  zugesicherte Schnittstelle.

## Konsequenzen

- **Die Meldung zitiert das Muster.** Mehr kann sie nicht: Ein regulärer
  Ausdruck sagt nicht, wie eine passende Nummer aussähe.
- **Ein Wechsel des Musters wirkt rückwärts.** Stammdaten gelten für jede
  Rechnung; eine alte Rechnung neu zu erzeugen, scheitert nach einem Wechsel.
- **Eine Rechnung ohne Nummer ist ausgeschlossen**, obwohl UStAE 14.5 Abs. 14
  sie Kleinunternehmern und Kleinbetragsrechnungen zugesteht. Ob sie möglich
  werden soll, ist eine fachliche Frage (#54); stellt sie sich, bleibt zu
  klären, woraus dann der Jobname und die DocumentID entstehen.
- **Das Format der Nummern steht an zwei Stellen**: im Vergabeskript, das
  zählt, und im Muster, das prüft (ADR-0031). Auseinanderlaufen können sie
  nicht still: `naechste-nummer.py --stammdaten` prüft jede Nummer, die es
  ausgibt, gegen das Muster. Legt der `rechnung`-Skill das Vergabeskript an,
  schlägt er das passende Muster vor; freiwillig bleibt es.
- **`InvoiceType.documentName` ist deutsch, in jeder Sprache**, weil der
  Jobname nicht an der Sprache hängen soll (ADR-0037).

## Aus ADR-0005

Inhaltlich bleibt alles, was heute gilt; die beiden Nachträge stehen jetzt im
Text. Weggefallen sind:

- **„Aus der Nummer entsteht der Dateiname“** als Begründung der Abbrüche.
  Seit ADR-0018 heißt das PDF wie die Rechnungsdatei (#297); die Abbrüche
  begründen jetzt die Verweise anderer Dateien und der Jobname.
- **„`naechste-nummer.py` kennt sein Schema weiter selbst“** samt Nachtrag aus
  #61. Seit ADR-0031 kennt das Format nur das Vergabeskript.
- **`RECHNUNGSNUMMER_FEHLT`.** Seit #514 bricht die leere Nummer beim Einlesen
  ab.
- Geschichte: der `InvoiceCalculator`, den es seit #172 nicht mehr gibt.

Entschieden in #54, ausgebaut in #61, #150, #297, #514 und #564.
