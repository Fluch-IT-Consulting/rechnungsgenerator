# Texte mit Platzhaltern sind ein Typ, und das Format setzt ihre Werte

Löst ADR-0019 ab.

Ein Wortlaut, der Werte nennt, ist ein `TextTemplate<V>` und kein String: der
Pflichtsatz einer Rechnungsart, `InvoiceType.mandatoryNote(language)`, ein
`TextTemplate<InvoiceVariable>` je Sprache (ADR-0037), und die Seitenzahl, die
ein Design unter `pruefung` nennt (`PageNumberText`, ADR-0036). Die Arbeit
teilen sich vier Stellen, jede kennt nur ihren Teil:

- **`TextTemplate<V>`** (`core.text`): ein Wortlaut, beim Bau zerlegt in
  festen Text und Variablen vom Typ `V`. Es kennt kein Ausgabeformat und kein
  Vokabular; ein Name, den `V` nicht kennt, wirft. Die Schreibweise `<<NAME>>`
  ist die aus ADR-0010.
- **Das Vokabular** ist ein Enum neben dem, der den Wortlaut schreibt:
  `InvoiceVariable` (`core.model`) mit `URSPRUNGSNUMMER` und `URSPRUNGSDATUM`
  für den Pflichtsatz, `PageNumberVariable` mit `SEITE` und `SEITEN` für die
  Seitenzahl.
- **`VariableResolver<V>`** (`core.text`) liefert zu jeder Variablen einen
  `TextValue`, einen Wert ohne Format: `Text` oder `Date`. Die Werte einer
  angenommenen Rechnung liefert `InvoiceVariableResolver` in `core.accepted`.
- **Das Format** entscheidet, wie fester Text und Werte aussehen:
  - `toLatex` in `pdf.render` maskiert den festen Text und setzt jeden Wert in
    `\zusammen`, ein Datum mit `DateFormat` in der Sprache der Rechnung;
  - `toPlainText` in `pdf.einvoice` setzt nichts um und schreibt ein Datum
    ausgeschrieben, für BT-22 im XML (ADR-0034).

`core.text` ist ein Blatt ohne Projektimporte. In `core.values` stehen nur
Werte.

## Warum

**Die Namen hält der Typ, nicht eine Konvention** (#283). Vorher kannten drei
Stellen die Namen als Zeichenkette: `InvoiceType` schrieb sie,
`InvoiceVariableResolver` beantwortete sie mit einem `when` über Strings, und
das Pflichtangaben-Netz ersetzte sie ein zweites Mal selbst. Jetzt zwingt eine
neue Variable jeden Resolver zur Antwort und ein neuer Werttyp jedes Format,
beides als `when` ohne `else`.

**Holen und Formatieren hängen an Verschiedenem.** Woher ein Wert kommt, hängt
an der Rechnung und ihrer Art. Wie er aussieht, hängt am Format. Wie der feste
Text aussieht, hängt *nur* am Format. Getrennt steht jedes davon einmal da:
das Maskieren einmal je Format, das Nachschlagen einmal je Vokabular. So kam
das XML mit einer zweiten Format-Funktion aus, ohne das Nachschlagen samt der
Frage nach der Rechnungsart zu wiederholen (#368).

**Das Netz holt die Werte selbst.** `MandatoryDetails` setzt den Pflichtsatz
mit einem eigenen `VariableResolver<InvoiceVariable>` aus der Rechnungsdatei
(ADR-0039). Holte es sie über den `InvoiceVariableResolver`, sähe es ein
falsches Datum von ihm als richtig an.

**Ein vertippter Name fällt beim Bau auf.** Ein Pflichtsatz wird zerlegt, wenn
`InvoiceType` geladen wird; dann wird jeder Test rot, der die Rechnungsart
anfasst, und nicht erst der Vergleich einer Stornorechnung. Eine Seitenzahl
kommt von außen, aus der `design.yaml`; dort ist ein unbekannter Name ein
Eingabefehler, und `PageNumberText` verlangt beide Variablen.

## Verworfen

- **`NoteVariable` und `NoteTemplate`**, die Namen aus #283. Sie machen den
  ersten Verbraucher zum Namen der Sache.
- **`TemplateVariable`.** `Template` ist in `pdf.render` die Vorlage des
  Designs, neben `TemplateValue` und `TemplateMacro`. Ein `TemplateVariable`
  läse sich als drittes Geschwister davon, also gerade als die Welt von
  `<<NAME>>`, die getrennt bleiben soll.
- **`MessageTemplate`.** „Message“ ist im Projekt die Meldung eines Befunds.
- **Die Variablen im `TextTemplate` verschachtelt**, als
  `TextTemplate.Variable`. Dann wüsste der allgemeine Typ, welche Werte es
  gibt, und das gehört zum Verbraucher.
- **Den Wortlaut aus Teilen bauen**,
  `TextTemplate.of("… ", URSPRUNGSNUMMER, " vom ", …)`. Ein Tippfehler wäre ein
  Übersetzungsfehler, aber der Satz läse sich nicht mehr am Stück, und der
  Laufzeitfehler kommt ohnehin in jedem Unit-Test.
- **Ein Resolver, der fertiges `Latex` liefert.** Jedes weitere Format hätte
  das Nachschlagen wiederholen müssen.
- **Ein Interface, das Text und Variable bündelt**, etwa
  `TextTemplateFormatter<V, R>`. Das Maskieren hängt nur am Format, der Wert
  auch am Vokabular und an der Rechnung; gebündelt müsste jedes LaTeX-Format
  das Maskieren wiederholen.
- **Der `InvoiceVariableResolver` im Pflichtangaben-Netz.** Siehe oben.

## Konsequenzen

- **Zwei Mengen von `<<NAME>>`, zwei Grammatiken.** Die Platzhalter der
  Design-Vorlage (`TemplateValue`) sucht `Template` mit seinem eigenen Muster,
  die Variablen eines Textes zerlegt `TextTemplate`. Die Schreibweise ist
  dieselbe, die Mengen sind es nicht: Ein Pflichtsatz kann kein `<<FIRMA>>`
  nennen, eine Sprachdatei gar keinen Platzhalter (ADR-0042).
- **Ein Fehler im Pflichtsatz steht in der Initialisierung eines Enums.** Der
  erste Zugriff auf `InvoiceType` wirft einen `ExceptionInInitializerError`
  mit der Meldung als Ursache, jeder weitere nur `NoClassDefFoundError`. Laut
  ist das, aber nicht freundlich zu lesen; die lesbare Meldung prüft
  `TextTemplateTest` mit einem eigenen Vokabular.
- **Eine weitere Variable** ist ein Eintrag in `InvoiceVariable` und ein Zweig
  in jedem Resolver, heute `InvoiceVariableResolver` und der in
  `MandatoryDetails`. Beide hält der Compiler an.
- **Ein weiterer Werttyp**, etwa ein Betrag, ist ein Eintrag in `TextValue`
  und ein Zweig in jedem Format, heute `toLatex`, `toPlainText` und die
  Klartext-Fassung in `MandatoryDetails`.
- **Ein weiteres Format** ist eine Funktion neben `toLatex` und
  `toPlainText`. Den `InvoiceVariableResolver` findet es bei der
  `AcceptedInvoice`, die es ohnehin braucht.
- **ADR-0010 gilt in zwei Punkten nicht mehr**: dass der Resolver fertiges
  `Latex` liefere und `String.escapeLatex(resolver)` den Satz zerlege, und der
  Preis „Die Namen prüft nicht der Compiler, aber der Build“. Der übrige ADR
  gilt: die Schreibweise, der eine Durchgang, der Wortlaut des Pflichtsatzes
  im Quelltext und nicht in den Stammdaten.

## Aus ADR-0019

Inhaltlich bleibt alles, was heute gilt; der Nachtrag steht jetzt im Text.
Weggefallen sind:

- **Die Pakete aus dem Stand von #283**: `values` für `TextTemplate`,
  `VariableResolver`, `TextValue` und `InvoiceVariable` und `generate.render`
  für das LaTeX-Format. Seit #310 und #312 liegen die Typen in `core.text` und
  `core.model`, seit #624 das Format in `pdf.render`.
- **„Der zweite Verbraucher ist schon da“** als Begründung mit dem
  `PflichtangabenTest`. Seit #368 ist das XML der zweite Verbraucher, seit
  #623 steht das Netz als `MandatoryDetails` im Produktionscode.
- **„Ein weiteres Format, etwa eine Notiz im ZUGFeRD-XML“** als Ausblick: Es
  ist `toPlainText`.
- Geschichte: „Das Satzbild ändert sich nicht“ beim Umbau in #283.

Entschieden in #283, ausgebaut in #310, #312, #368, #405, #621, #623 und
#624.
