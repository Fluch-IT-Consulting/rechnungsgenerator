# Der Renderer liefert Inhalt, die Vorlage setzt ihn

Löst ADR-0017 ab.

Abstände, Schriftgrad, Farbe, Linien, Beschriftungen, Trenner, Ort und
Reihenfolge stehen im Design: in `vorlage.tex` und, was an der Sprache hängt,
in der Sprachdatei (ADR-0037). Der Renderer liefert Werte und Makroaufrufe
und entscheidet, **ob** etwas dasteht, nicht, wie es aussieht. Er schreibt
kein LaTeX von sich aus: keinen Längennamen, kein `\\`, kein `\mbox`.

Die Grenze läuft nicht zwischen Kotlin und LaTeX, sondern zwischen zwei Arten
von Angaben:

- Eine **einzelne Angabe**, jede Angabe der Stammdaten und jede Kopfangabe wie
  Zahlungsziel oder Kundenreferenz, kommt als eigener Platzhalter und darf
  leer sein. Ob sie dasteht, entscheidet der Renderer über leer oder nicht
  leer; wo sie steht, wie sie heißt und was sie trennt, entscheidet die
  Vorlage. Sie fragt dafür nur `\ifblank` aus etoolbox.
- **Wiederholtes und fachliche Sätze**, Positionen, Summen, Absetzung,
  Pflichtsatz, Skonto und der Bankblock, kommen als Makroaufruf oder gar
  nicht. Hier liegt das „ob“ beim Renderer, weil es an der Rechnungsart
  hängt.

Drei Ausnahmen, jede begründet:

- **Ein Wortlaut mit fachlicher Aussage** kommt auch als Beschriftung aus
  Kotlin, etwa `ZEITRAUM_BESCHRIFTUNG` mit „Voraussichtlicher
  Leistungszeitraum“. Das ist kein Satzbild.
- **Die Absetzung behält ihre Wörter in Kotlin.** „Restbetrag“ steht im
  Glossar und ist ein Fachbegriff; die Zeile je Abschlag nennt Nummer, Datum
  und Vereinnahmung, ein Satz mit fachlicher Aussage. Den Summenblock
  beschriftet dagegen die Vorlage (`\nettozeile`, `\steuerzeile`,
  `\gesamtzeile`), Kotlin liefert Satz und Beträge (#217).
- **`EMPFAENGER` ist ein Block.** Ob die Landzeile dasteht, hängt an
  `isDomestic`, und wo Postleitzahl, Ort und Landzeile stehen, ist
  Postkonvention und kein Satzbild. Was darin Satzbild ist, die Versalien des
  Landes, setzt die Vorlage im Makro `\landzeile`.

## Warum

**Satzbild gehört vor Augen.** Wer einen Abstand ändern will, soll die Datei
öffnen, in der er ihn sieht, und nicht zwei Dateien treffen müssen. Stünden
die Millimeter in Kotlin, entschiede ein Design sein Aussehen an einer
Stelle, die kein Design kennt.

**Was in der Vorlage steht, prüft kein Compiler, also ist die Naht
aufgezählt.** `TemplateValue` nennt jeden Platzhalter, `TemplateMacro` jedes
Makro samt Stelligkeit. Die Werte entstehen in einem `when` ohne `else` über
`TemplateValue`: Ein neuer Platzhalter zwingt zur Entscheidung.

**Die Vorlage ist ein Typ, kein String.** `Template` hat einen privaten
Konstruktor und entsteht nur über `Template.of`, derselbe Zug wie bei der
`AcceptedInvoice`: Was ungeprüft ist, lässt sich nicht bauen. `TemplateCheck`
hält Vorlage und Sprachdatei zusammen gegen die Naht:

- die Grundlage direkt nach `\documentclass` (ADR-0022) und `\input{sprache}`;
- jedes Makro, das der Renderer aufruft, mit seiner Stelligkeit;
- kein Platzhalter, den der Renderer nicht kennt, und keiner in der
  Sprachdatei;
- die Pflicht-Platzhalter und die Zahlungsangabe, siehe unten;
- ein Währungszeichen für jede Währung des Designs (ADR-0038).

Ein Mangel ist ein Eingabefehler mit Datei und Zeile, alle auf einmal, denn
ein Design kann von außen kommen (ADR-0036). Liefert dagegen der Renderer
etwas Falsches, ist das ein Fehler im Programm: `fillIn` prüft mit `check`,
dass jeder Platzhalter der Vorlage einen Wert bekommt und kein Wert ein `\\`
enthält. Kommentarzeilen streicht `Template.of` vor dem Füllen, damit eine
geänderte Kommentarzeile keine Vergleichsdatei rot macht.

**Rohes LaTeX im Renderer ist eine Fehlerquelle mit Satzbild-Folgen.** Ein
vertippter Längenname fiele erst LuaLaTeX auf, und eine Zeile, die nach
einem `\\` mit `[` beginnt, läse LaTeX als Abstandsangabe und bräche ab.
Deshalb verbinden `\zeilenwechsel` und die Trenner der Vorlage die Zeilen,
die Abschlusszeile eines Betragsblocks beendet die Zeile davor selbst, und
das `{}`, das `Latex.macro` hinter ein Makro ohne Argument setzt, schließt den
Abstandsfall aus.

**Pflicht ist, was an Rechnungsart oder Rechnung hängt.** `fillIn` verlangt
nur eine Richtung: Jeder Platzhalter der Vorlage bekommt einen Wert. Die
Gegenrichtung verböte einem Design, einen Wert nicht zu setzen. Stattdessen
verlangt der Bau der Vorlage die Platzhalter mit `TemplateValue.required`;
ließe ein Design sie weg, fehlte auf einem Teil der Rechnungen eine Angabe,
und kein Beispiel zeigte es.

- **Keine Pflicht für die Stammdaten**: „Steuernummer *oder* USt-IdNr.“ lässt
  sich als Kennzeichen nicht ausdrücken. Das prüft das Pflichtangaben-Netz am
  fertigen PDF (ADR-0039).
- **Keine Pflicht für einen Schalter** (`LOGO`, `RABATTSPALTE`), der nur
  sagt, ob die Vorlage ein Mittel einsetzt, und für die Einleitung, die ein
  Design weglassen darf.
- **Freiwillig heißt nicht frei**: Kundennummer, Auftragsnummer,
  Kundenreferenz und der Schlusssatz aus `bemerkung` bleiben Pflicht. Das
  sind Angaben, die jemand für diese eine Rechnung hingeschrieben hat.

**Eine benannte Regel neben der Pflichtliste, und nur eine.**
`TemplateValue.ZAHLUNGSANGABE`: Jede Vorlage sagt etwas über die Zahlung,
`helsinki` das Zahlungsziel als Datum im Kopf, `prag` die Frist als Satz unter
den Summen (#211). Pflicht ist keiner der beiden Platzhalter, aber einer von
beiden, geprüft beim Bau der Vorlage statt am fertigen PDF.

**Kotlin bestimmt, was dasteht, die Vorlage, wie es aussieht**, auch
innerhalb eines Blocks. Die Landzeile kommt als `\landzeile{Österreich}`, der
Name, wie er geschrieben wird; die Versalien nach DIN 5008 setzt die Vorlage
mit `\MakeUppercase` (#374), derselbe Schnitt wie bei den Ziffern (ADR-0021).

**Die Reihenfolge der Anschrift wählt das Land des Kunden** (BT-55), nicht die
Sprache der Rechnung (#521). `MetadataBlocks` kennt nur die Ausnahmen nach den
Adressdaten von libaddressinput: Postleitzahl unter dem Ort in
Großbritannien und Irland, dahinter in Malta und den USA, nach einem Komma in
Lettland, in Ungarn Ort vor Straße und Postleitzahl zuletzt. Jedes andere
Land bekommt `PLZ Ort`.

## Verworfen

- **Bedingungen in der Vorlage über `\ifblank` hinaus.** Was an der
  Rechnungsart hängt, würde sonst je Design neu entschieden, ohne Compiler,
  und zwei Designs könnten dieselbe Frage verschieden beantworten.
- **Eine allgemeine Liste von Platzhaltergruppen** statt der einen Regel
  `ZAHLUNGSANGABE`. Ein zweiter Fall soll hingeschrieben werden, nicht als
  Listeneintrag hereinkommen: Wer ihn hinschreibt, steht vor der Frage, welche
  Art von Angabe er vor sich hat. Derselbe Zug wie `InvoiceType` ohne
  Vorgabewerte (ADR-0009).
- **Eine eigene Funktion für jede Angabe mit Formatierschritt.** Eine einzelne
  Angabe steht mit ihrer Zeile direkt im `when` von `InvoiceRenderer.values`,
  auch mit `formatted()` oder `DateFormat`. Eine eigene Funktion bekommt nur,
  was *entscheidet*, wie `MetadataBlocks` die Anschrift. Wer beim Lesen in eine
  andere Datei springt, soll dort eine Entscheidung finden und nicht einen
  Pfad.
- **Den Unterschied im Einzug einebnen** zwischen der Zweitzeile einer
  Position und der eines Abschlags. Das ist Satzbild und gehört vor Augen.
- **Ein zweiter Weg in `escapeLatex`, der in Daten jeden Punkt entschärft.**
  Im ganzen Dokument gilt `\frenchspacing`, weil sich in Eingabedaten nicht
  erkennen lässt, wo ein Satz endet („Dr. Erika“). Den breiten Abstand setzt
  allein `\hinweisabsatz` für die eigenen Sätze des Programms.
- **Ein Platzhalter `LAND`**, den die Vorlage mit `\ifblank` anhängt. Er gäbe
  der Vorlage den Ort der Zeile, und den schreibt die Post vor.
- **Die Versalien des Landes in Kotlin.** Dann läge eine Schreibweise im
  Renderer.
- **Platzhalter für Postleitzahl und Ort**, die Reihenfolge in der Vorlage.
  Jedes Design müsste die Länder kennen, ohne Compiler.
- **Eine Tabelle aller Länder** oder **libaddressinput als Abhängigkeit.**
  `CountryCode` führt bewusst keine Liste der Staaten (#374); die Tabelle nennt
  nur die Ausnahmen, und für sie wöge eine Bibliothek mehr als die Tabelle.

## Konsequenzen

- **Ein neues Design ist eine Vorlage und kein Code** (ADR-0041). Es kommt mit
  demselben Vokabular aus; wer ein Wort braucht, das `TemplateValue` und
  `TemplateMacro` nicht haben, stellt die Frage nach der Art der Angabe neu
  und baut nicht am Renderer vorbei. Ändert sich das Vokabular, ändert sich
  der Vertrag der Designs (#622).
- **Die Spaltenzahl steht an einer Stelle.** Eine Tabellenzeile ist ein Makro,
  `\positionszeile` mit sieben Argumenten, statt in Vorlage und Kotlin
  getrennt getroffen zu werden.
- **Die Vorlage darf mehr Makros haben, als der Renderer aufruft**, etwa
  `\kopfperson` in `helsinki`. Geprüft wird nur, dass sie jedes kennt, das er
  aufruft.
- **Ein Datum trägt ein geschütztes Leerzeichen** nach dem Tag, damit es auch
  unter `\frenchspacing` keine Lücke bekommt. In den XMP-Metadaten wäre `~`
  ein Zeichen, dort gilt `DateFormat.dateInMetadata`.
- **Die Tests mit kaputten Vorlagen gehen durch `Template.of`**, also durch
  dieselbe Tür wie der Betrieb.

## Aus ADR-0017

Inhaltlich bleibt alles, was heute gilt; die beiden Nachträge zur Landzeile
und zur Reihenfolge der Anschrift stehen jetzt im Text. Weggefallen sind:

- die Pfade `templates/helsinki.tex` und `templates/prag.tex`; seit #621 ist
  jedes Design ein Ordner (ADR-0041);
- `GermanFormat`, das heute `DateFormat` heißt, für jede Sprache;
- Geschichte: die fünf `internal`-Funktionen vor `Template`, das rohe LaTeX
  im Renderer vor dem Umbau und dass die Begründung bis #284 allein in
  CLAUDE.md stand.

Festgehalten in #284. Entschieden in #76, #143, #147, #187, #188, #201, #209,
#211, #217, #244, #248 und #249, ausgebaut in #374, #521 und #620.
