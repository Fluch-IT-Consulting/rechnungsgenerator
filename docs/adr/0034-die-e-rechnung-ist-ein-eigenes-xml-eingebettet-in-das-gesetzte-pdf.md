# Die E-Rechnung ist ein eigenes XML, eingebettet in das gesetzte PDF

Löst ADR-0023 ab, zusammen mit ADR-0035, das das Auslesen übernimmt.

`erzeuge --zugferd` erzeugt statt eines PDF/A-1b ein PDF/A-3u mit
eingebettetem CII-XML im Profil EXTENDED. Ohne den Schalter bleibt alles beim
PDF/A-1b. Mit ihm läuft `erzeuge` so:

1. Aus derselben `AcceptedInvoice` liefert der Renderer die LaTeX-Quellen und
   `CiiWriter` in `pdf.einvoice` das XML. `PdfSources` trägt es als
   Anhang.
2. Mustangs Validator prüft das XML gegen Schema und Schematron des Profils,
   noch bevor LuaLaTeX setzt.
3. LuaLaTeX setzt ein PDF/A-1b.
4. `EInvoiceEmbedder` macht daraus mit Mustang (`ZUGFeRDExporterFromA1`) ein
   PDF/A-3u mit dem XML als `factur-x.xml`. XMP, Info-Dictionary und das Datum
   am Anhang kommen aus dem PDF/A-1b.
5. `PdfAValidator` prüft das Ergebnis als PDF/A-3u, eingebaut oder extern
   (ADR-0014).

Ans Ziel kommt nur, was beide Prüfungen besteht. Zieldatei, Name und
Überschreibschutz bleiben, wie ADR-0018 sie festlegt.

## Warum

**Profil EXTENDED, für alle Arten gleich.** Nur dort bildet
`SpecifiedAdvancePayment` die Abschläge der Schlussrechnung mit ihrer
Steueraufteilung ab (ADR-0002). Ein Profil für alle Arten heißt ein Writer und
kein Zweig je Art.

**Der Generator schreibt das XML selbst**, mit `javax.xml` aus dem JDK.
Mustangs eigenes Modell scheidet aus, beides im Prototyp nachgemessen (#363):

- Es kann `SpecifiedAdvancePayment` nicht schreiben; das Element fehlt samt
  `PaidAmount` und `IncludedTradeTax`.
- Es rechnet die Positionen selbst, und anders als ADR-0013: Bei 10.000
  zufälligen Positionen mit Rabatt wich das Netto bei 404 um einen Cent ab.
  Das XML ist die maßgebliche Fassung der E-Rechnung und darf keine andere
  Zahl tragen als das Blatt. Mit eigenem Writer kommt jede Zahl aus der
  `CalculatedInvoice`, wie im PDF.

**Das XML kommt nachträglich ins PDF.** PDF/A-3 verlangt mehr als einen
Anhang: `/AFRelationship /Alternative`, den Eintrag unter `/AF` und ein im XMP
erklärtes Schema `fx:`. Mustang baut das alles; im Satz wäre es Handarbeit in
TeX (siehe „Verworfen“).

**Dieselben Quellen, dasselbe PDF** (ADR-0005, #202). Mustang setzt von sich
aus die Uhrzeit ein und schreibt das XMP neu, wobei Titel, Beschreibung und
Sprache verloren gehen. Weil `setXML` das Dokument vollständig vorbereitet,
lässt es sich vor dem einzigen Speichern mit PDFBox korrigieren: Übernommen
wird das XMP des PDF/A-1b (mit `pdfaid` auf 3/U und Mustangs `fx:`-Teil), sein
Info-Dictionary und als Datum am Anhang das Rechnungsdatum. Die Trailer-ID
bildet `LatexCompiler`, und das XML geht in sie ein (#499): Das PDF/A-1b und
das PDF/A-3u derselben Rechnung tragen verschiedene IDs, und eine Fassung, die
nur das XML ändert, ändert auch die ID.

**PDF/A-3u, ohne Schalter für 3b.** Mustang erklärt das Ergebnis als 3u, und
das hielt in #363 an allen damals 13 Beispielrechnungen in helsinki, helsinki
mit Logo und prag mit Logo, im eingebauten wie im externen veraPDF. Wer 3b annimmt, nimmt auch 3u an.

**Jeder Prüfer hat eine Aufgabe.** Über das PDF/A urteilt die Naht
`PdfAValidator`, mit dem Profil als Angabe; ADR-0014 gilt ganz, samt externem
Prüfer (`verapdf -f 3u`). Mustang urteilt nur über das XML, und zwar vor dem
Satz: Ein ungültiges XML ergibt gar kein PDF und ist ein Fehler des
Generators, kein Urteil über die Rechnung. Nötig ist die Prüfung bei jedem
Lauf, denn der Exporter prüft nichts; im Prototyp bettete er auch ein XML ohne
Länderkennungen und mit falschem Gesamtbetrag ein.

**Der Schnitt folgt den bestehenden Nähten.** `CiiWriter` liest die
`AcceptedInvoice` wie der Renderer und liegt neben ihm in der Strecke, in
`pdf.einvoice`.
Einbetten gehört zum Satz und liegt hinter der Naht `Typesetter` in
`pdf.typesetting`; der Prüfer des XML liegt im Rand
`toolchain.validation` (ADR-0029). Der Schalter ändert nur, was in
`PdfSources` steht und nach welchem Profil geprüft wird; `run` in `erzeuge`
hat keinen zweiten Zweig.

## Was das XML trägt

Wo das Blatt und EXTENDED dasselbe sagen können, sagen sie es gleich. Die
Entscheidungen, die sich nicht von selbst ergeben:

- **Steuerkategorien.** Alle aus `TaxCategory`. O neben anderen Kategorien
  und die USt-IdNr. des Verkäufers bei O bleiben erlaubt: Der Kern der EN
  16931 verbietet beides (BR-O-02, BR-O-11 bis BR-O-14), EXTENDED nicht.
  Wechselt das Profil, etwa zu XRechnung, ist die Frage neu zu stellen. Der
  Befreiungsgrund steht in der Aufschlüsselung und an jeder Position, beide
  Male der Grund der Gruppe (`BR-FXEXT-E-08rev`); die Gruppe einer Position
  sagt `CalculatedInvoice.vatGroupOf`. Bei O steht an der Position kein Satz
  (BR-O-05), in der Aufschlüsselung die 0.
- **Rabatt** als Abschlag auf die Position (BG-27) mit Code 95 und ohne Text
  (ADR-0013): ein Satz mit seiner Basis, ein Betrag allein.
- **Skonto** strukturiert, je Stufe `ApplicableTradePaymentDiscountTerms` mit
  Frist ab Rechnungsdatum und Satz, ohne Betrag wie auf dem Blatt; davor die
  Zahlungsbedingung mit dem Zahlungsziel.
- **Der Pflichtsatz der Art** ist eine Notiz (BT-22), nach Einleitung und
  Bemerkung. Gesetzt wird er mit `toPlainText`, dem Format neben `toLatex`
  (ADR-0019), ein Datum ausgeschrieben wie auf dem Blatt. Dass der Zeitraum
  einer Abschlagsrechnung voraussichtlich ist, sagt allein dieser Satz;
  EXTENDED hat dafür kein Feld.
- **Die Abschlagsrechnung** trägt den Tag der Vereinnahmung als
  Steuerzeitpunkt (BT-7): Die Steuer auf eine Anzahlung entsteht mit ihrem
  Eingang. Steht er nicht fest, fehlt er, wie auf dem Blatt.
- **Das Storno** nennt die Ursprungsrechnung im Pflichtsatz und als Bezug
  (BG-3) mit Nummer und Datum. Mengen und Rabattbeträge stehen negativ, wie
  sie gerechnet sind; Bankverbindung und Zahlungsbedingungen entfallen mit
  `requestsPayment`, wie auf dem Blatt.
- **Die Schlussrechnung** trägt je abgesetzten Abschlag ein
  `SpecifiedAdvancePayment`: gezahlter Betrag, Tag der Vereinnahmung, die
  Abschlagsrechnung mit Nummer, Code 386 und Datum, je Steueranteil
  Kategorie, Satz und Steuer – ohne Netto: BG-X-46 hat kein Feld dafür, und
  das Schematron meldet ein `BasisAmount` als nicht verwendet (#453). Das
  Netto bleibt in der Rechnungsdatei, weil `ABSCHLAG_PRUEFSUMME` und das Blatt
  es brauchen. Die Summe steht als `TotalPrepaidAmount`, der Restbetrag als
  `DuePayableAmount`; die Aufschlüsselung bleibt die der Gesamtleistung.
- **Das Lieferland (BT-80) steht auf jeder Art** und ist der Leistungsort
  (#452, #472). ZUGFeRD 2.5.2 verlangt es mit BR-FX-DE-04, weil unser
  Zeitraum in BG-14 steht und es kein Lieferdatum gibt. Den Ort sagt die
  Kategorie, wie BR-IC-12: Enthält die Rechnung S, Z oder E, ist es das Land
  des Verkäufers, sonst das des Kunden; K geht vor. Die Abschlagsrechnung,
  die BR-FX-DE-04 ausnimmt, trägt es trotzdem: So hat der Writer keinen Zweig
  nach der Art, und `ApplicableHeaderTradeDelivery` bleibt nicht leer.

**Nichts fehlt still.** Was eine Art zusätzlich trägt, entscheidet ein `when`
ohne `else` über `InvoiceKind`. Kann der Writer eine Angabe nicht schreiben,
bricht `erzeuge --zugferd` mit einer Kennung für genau sie ab, statt sie
wegzulassen.

## Was die Tests halten, weil Mustang es nicht prüft

- **Satz × Basis eines Rabatts und den einzelnen Abschlag** rechnet Mustang
  nicht nach, nur Summen (BR-FXEXT-CO-16). `CiiWriterTest` hält beide
  wörtlich fest.
- **`successful-report`** übergeht Mustang; es wertet nur `failed-assert` aus.
  `CiiWriterTest` wendet das Schematron von EXTENDED selbst an und duldet
  keinen, dazu keine Warnung, auch keine ohne `[ID …]`. Für das eigene XML
  genügt das; `erzeuge` selbst bleibt dafür blind.
- **BR-FX-DE-04** steht in der Tabelle der hybriden Geschäftsregeln, nicht im
  Schematron. Das Lieferland halten die Vergleichsdateien je Art fest.
- **Zwei Eigenheiten von Mustang**, die nirgends zugesagt sind: Das Dokument
  ist nur über das `protected`-Feld `doc` erreichbar, und `setXML` ruft
  `prepare()` selbst; ein zweiter Aufruf hängt das XML zweimal an, und
  veraPDF bemerkt es nicht. `EInvoiceEmbedderTest` hält fest: dieselben
  Quellen ergeben dieselben Bytes, das PDF trägt genau einen Anhang, und die
  Metadaten sind die des PDF/A-1b.
- **Dass Mustangs Validator ein XML ohne PDF annimmt**
  (`validate(byte[], String)`), sagt seine Dokumentation nicht.
  `EInvoiceValidatorTest` hält es fest, samt Gegenprobe gegen BR-09.

## Verworfen

- **Das XML im Satz einbetten**, mit `pdfx` in der Option `a-3b`. Es bliebe
  bei einem Schreiber des PDF, aber `fx:`, `/AF` und `/AFRelationship` wären
  Handarbeit in der Grundlage (ADR-0022). Das CTAN-Paket `zugferd` verlangt
  `\DocumentMetadata` statt `pdfx` und kennt kein EXTENDED.
- **Das XML aus Mustangs Modell**, siehe „Warum“.
- **EN16931 und EXTENDED nur für die Schlussrechnung.** Zwei Profile hießen
  zwei Zweige im Writer.
- **Ein eigenes Kommando oder `--format pdfa|zugferd`.** Ein Kommando wäre
  der zweite Weg zu einer Rechnungsdatei (#359), eine Auswahl hielte Platz
  für Formate frei, die niemand angefragt hat.
- **Ein Schalter `--pdfa-3b`.** Das einzige bekannte Risiko für 3u ist ein
  Logo, dessen Schrift keine Unicode-Zuordnung trägt (ADR-0012), und das
  fängt die Prüfung als Abbruch. Der Schalter kommt mit dem Fall.
- **Mustang prüft PDF und XML zusammen.** Dann urteilten zwei Prüfer über das
  PDF/A, und der externe aus ADR-0014 fiele weg.
- **Eine Regel gegen O neben anderen Kategorien.** Sie lehnte eine Rechnung
  ab, die Blatt und Profil annehmen.
- **Der Skonto-Freitext der XRechnung** (`#SKONTO#TAGE=…#PROZENT=…#`), allein
  oder zusätzlich. Er ist die Behelfslösung für Profile ohne strukturierte
  Bedingungen; doppelt geführt müsste der Empfänger entscheiden, welche gilt.
- **Als Lieferland das Land des Kunden** (§3a Abs. 2 UStG gilt nur zwischen
  Unternehmern), **der Ort, an dem der Kunde die Leistung empfängt**, oder
  **eine eigene Angabe in der Rechnungsdatei**. Die ersten beiden stellten
  ein fremdes Land neben deutsche Umsatzsteuer; die Kategorie trägt die
  Entscheidung über den Ort schon.
- **Ein Abbruch, wo das Lieferland unsicher ist.** Er nähme
  `umsatzsteuer-in-dollar.yaml` die XML-Prüfung (#418).

## Konsequenzen

- **Abhängigkeiten:** `org.mustangproject:library` und
  `org.mustangproject:validator`, beide unter Apache-2.0. veraPDF läuft in der
  Familie `-jakarta`, die Mustang nachzieht; sonst lägen rund 800 Klassen
  doppelt im Klassenpfad. Ausgeschlossen sind `org.apache.xmlgraphics`
  (Mustangs Sichtfassung) und `com.helger:en16931-cii2ubl` (die Umwandlung nach
  UBL). Kommt je XRechnung in UBL, kehrt Letzteres zurück.
- **Laufzeit:** Ohne Schalter wie zuvor; mit `--zugferd` kamen in #363 rund
  3,5 bis 4,5 s dazu, fast alles für das Schematron.
- **Ein Versionssprung von Mustang** wird zuerst an `EInvoiceEmbedderTest`
  gelesen. Bringt er eine neue ZUGFeRD-Fassung, braucht `CiiWriterTest` den
  neuen Pfad zum Schematron.
- **Kein Anlass für die aufgeschobenen Umbauten.** ZUGFeRD schafft keinen
  zweiten Weg zu einer Rechnungsdatei (#359), keinen zweiten Verbraucher des
  Kerns (`docs/notizen/2026-09-14-umbauten-vor-dem-wachsen.md`) und keinen
  Grund zu signieren. Signiert wird aus anderem Anlass, mit und ohne
  `--zugferd` (ADR-0051).

## Aus ADR-0023

Inhaltlich bleibt alles bis auf den Schnitt der Werkzeuge nach Verbraucher,
den ADR-0029 aufgehoben hat. Weggefallen ist nur Geschichte: die Umsetzung in
Schritten samt `ZUGFERD_NOCH_NICHT_MOEGLICH` (#366 bis #369), die Zahlen zur
Auslieferung (#363) und die Korrektur zur Trailer-ID (#499).

Entschieden in #363, ausgebaut in #366, #367, #368, #369, #452, #453, #472
und #499.
