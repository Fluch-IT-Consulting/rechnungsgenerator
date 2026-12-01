# `xml` prüft eine E-Rechnung und gibt ihr XML aus

Löst ADR-0023 ab, zusammen mit ADR-0034, das das Erzeugen übernimmt.

`rechnungsgenerator xml rechnung.pdf` prüft, ob ein PDF eine gültige
E-Rechnung nach ZUGFeRD ist, und gibt dann ihr XML auf stdout aus. Angenommen
wird jede E-Rechnung nach ZUGFeRD oder Factur-X, nicht nur die eigene.
Scheitert eine Prüfung, bleibt stdout leer, und auf stderr stehen alle Gründe
auf einmal. Eine Warnung ist ein Hinweis auf stderr; das XML kommt trotzdem.

## Warum

**Ein Kommando nach dem, was auf stdout steht**, wie `abschlaege`. Ein
Schalter an `erzeuge` wäre ein Aufruf, der mal ein PDF und mal etwas anderes
ausgibt (ADR-0003).

**Jeder Prüfer hat eine Aufgabe**, wie beim Erzeugen (ADR-0034). veraPDF
urteilt über das PDF/A, und zwar gegen das Profil, als das sich die Datei in
ihrem XMP ausgibt (`pdfaid:part`, `pdfaid:conformance`). Verlangt ist ein
PDF/A-3 in a, b oder u; ein PDF/A-1 oder ein PDF ohne diese Angabe bricht ab.
Mustang urteilt über das XML und erkennt das Profil am XML selbst.

**Der Prüfer des XML liefert ein Ergebnis, statt zu werfen.** Beim Erzeugen
ist ein Verstoß eine Lücke im Generator, hier ist das XML die Eingabe.
`EInvoiceValidator` liefert deshalb Fehler und Warnungen, wie `PdfAValidator`
ein `ValidationResult`, und jedes Kommando entscheidet selbst.

**Ausgepackt wird mit PDFBox**, im Namensbaum der Anhänge samt Kindknoten,
nach den Namen der Fassungen: `factur-x.xml`, `zugferd-invoice.xml`,
`xrechnung.xml` und `ZUGFeRD-invoice.xml` aus ZUGFeRD 1. Verglichen wird
genau, denn 2.0 und 1 unterscheiden sich nur in der Schreibweise. Kein oder
mehr als ein Anhang bricht ab. Das XML geht als Bytes auf den Ausgabestrom und
nicht über `echo`: Eine andere Kodierung als UTF-8 käme sonst verändert
heraus.

**Nur ein Profil der EN 16931 ist eine E-Rechnung** (#399). Ein XML, dessen
BT-24 (`GuidelineSpecifiedDocumentContextParameter`) nicht mit
`urn:cen.eu:en16931:2017` beginnt, bricht ab: MINIMUM, BASIC-WL und
ZUGFeRD 1. Mustang prüft jedes gegen sein eigenes Profil und findet nichts,
aber eine E-Rechnung nach §14 Abs. 1 UStG ist keines davon (BMF-Schreiben vom
15.10.2024). Die Kennung liest `SpecificationIdentifier` selbst: Das Format
von Mustangs Bericht ist nirgends zugesagt, das Feld dagegen von der Norm.

**Innerhalb Deutschlands gilt das XML** (#450). Sitzen Verkäufer (BT-40) und
Käufer (BT-55) beide in Deutschland, ist ein Verstoß gegen das PDF/A ein
Hinweis und kein Abbruch: Das XML kommt auf stdout, der Exitcode ist 0. So
sagt es BR-FX-DE-03 aus der Tabelle der hybriden Geschäftsregeln, gelesen in
ZUGFeRD 2.3.2 und 2.5.2: Bei einer solchen Rechnung ist seit 1.1.2025 das
eingebettete XML die Rechnung, und der Empfänger kann eine berichtigte Fassung
verlangen. Strenger als die Norm soll das Kommando nicht urteilen.

- **Eng ausgelegt.** Der Wortlaut der Regel nennt Fehler gegen PDF/A
  allgemein, ihre Kommentarspalte nur das XMP-Erweiterungsschema. Die
  Nachsicht gilt deshalb nur, wenn die Datei sich als PDF/A-3a, -3b oder -3u
  ausgibt und veraPDF gegen genau dieses Profil geprüft hat. Gibt es
  daneben einen anderen Grund zum Abbruch, steht der PDF/A-Verstoß als Grund
  daneben.
- **Deutschland und nicht Inland.** Die Regel meint wörtlich Deutschland;
  eine Rechnung innerhalb Frankreichs ist nach dem Glossar eine
  Inlandsrechnung, aber kein Fall von BR-FX-DE-03.
- **Die Länder liest `PartyCountries`** aus der Anschrift direkt an der
  Partei, ohne Mustangs Modell. Fehlt eines, gilt die Nachsicht nicht; die
  Prüfung des XML lehnt es ohnehin ab (BR-09, BR-11).
- **`erzeuge` bleibt streng.** Was der Generator selbst setzt, muss das PDF/A
  bestehen, auch innerhalb Deutschlands.

**Den Kern kennt `xml` nicht.** Es liest keine Rechnungsdatei und baut kein
Modell; es reicht Bytes durch. Damit bekommt der Kern keinen zweiten
Verbraucher.

## Verworfen

- **Mustangs `ZUGFeRDInvoiceImporter`.** Er kennt die Namen der Fassungen,
  schreibt aber einen Lesefehler nur ins stummgeschaltete Protokoll, nimmt
  von mehreren Anhängen still den letzten und liest eine Datei, die kein PDF
  ist, als XML.
- **Ein Schalter, der ohne Prüfung auspackt.** Er hätte einen Grund:
  nachzusehen, warum eine empfangene Rechnung scheitert. Er kommt mit dem
  Fall; bis dahin tut es `pdfdetach`.
- **`--externe-pdfa-pruefung` für `xml`.** Die Naht erlaubt ihn jederzeit,
  gefragt hat niemand.
- **Eine Kennung in `Rule`.** Befunde betreffen eine Rechnungsdatei
  (ADR-0004), und eine solche liest `xml` nicht. Die Prüfer nennen ihre
  eigenen Kennungen: die Klausel der Norm und `BR-…`.
- **Das XML einlesen oder zeigen.** Daraus entsteht weder eine Rechnungsdatei
  noch ein Modell noch eine Sichtfassung.
- **Ein Profil außerhalb der EN 16931 annehmen, mit Hinweis.** Dann
  versprächen Kommando und Glossar etwas anderes, als das Programm tut.
- **Eine Liste der abgelehnten Profile.** Sie deckte die heute bekannten ab
  und ließe ein unbekanntes still durch.
- **Die Nachsicht für jeden Fehler im PDF/A**, auch für ein PDF/A-1 oder ein
  PDF, das sich nicht als PDF/A ausgibt. Das ist keine E-Rechnung mit einem
  Formfehler.
- **Das Inland des Verkäufers statt Deutschland.** Das Glossar trennt beides
  mit Absicht.

## Konsequenzen

- **Blind für `successful-report`.** Mustang übergeht ihn (ADR-0034). Für das
  eigene XML hält `CiiWriterTest` das; für fremde Rechnungen bräuchte `xml`
  eine eigene Auswertung des Schematrons, und die kommt mit einem Fall.
- **Ein gemeinsamer Leser für den Kopf des XML** kommt erst mit einem dritten
  Feld neben BT-24 und den Ländern.

## Aus ADR-0023

Inhaltlich bleibt alles. Weggefallen ist der Umzug der Prüfer in einen
gemeinsamen Rand: Wo welches Werkzeug liegt, sagt ADR-0029.

Entschieden in #380, ausgebaut in #399 und #450.
