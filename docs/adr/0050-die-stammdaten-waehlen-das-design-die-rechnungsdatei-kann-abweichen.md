# Die Stammdaten wählen das Design, die Rechnungsdatei kann abweichen

Löst ADR-0041 ab. Eigene Designs neben den Stammdaten regelt ADR-0036.

Die Stammdaten wählen das Design der Rechnungen: `design: prag`, ohne Eintrag
`helsinki`. Eine Rechnungsdatei kann davon abweichen, mit `design: <name>`
oben neben `art`, `sprache` und `waehrung` (#701). Eingebaut sind `helsinki`
und `prag`; daneben kann eine Wurzel eigene Designs haben (ADR-0036), und
beide Dateien wählen sie auf demselben Weg. Jedes Design ist ein Ordner mit
`design.yaml`, `vorlage.tex` und je Sprache einer Sprachdatei (#621), und
jedes füllt derselbe Renderer mit denselben Werten und Makroaufrufen.

Aufgelöst wird nur das Design, das gesetzt wird, und an einer Stelle,
`OwnDesigns.chosen`: das der Rechnungsdatei, sonst das der Stammdaten. Ein
unbekannter Name ist ein Eingabefehler, der Datei und Schlüssel nennt, in denen
er steht. Ein unbrauchbares Design in den Stammdaten stört eine Rechnung nicht,
die ein anderes wählt. Das gewählte Design ist ein Eingang der Prüfung:
`AcceptedInvoice.check` nimmt es, `DesignRules` prüft es, und die angenommene
Rechnung trägt es zum Satz. `abschlaege` setzt nichts und löst keines auf.

Wo die Grenze zwischen Renderer und Vorlage läuft, sagt ADR-0042: Der Renderer
entscheidet, *ob* etwas dasteht, die Vorlage, *wie* und *wo*. Für die Designs
heißt das:

- **Feste Texte gehören zum Design.** Ob es „Rechnungsnr.“ heißt oder
  „Rechnungsnummer“, „Nettobetrag“ oder „Zwischensumme (netto)“, entscheidet
  die Vorlage, in ihrer Sprachdatei (ADR-0037).
- **Ein Wortlaut mit fachlicher Aussage kommt aus Kotlin**, auch wenn er als
  Beschriftung dasteht: `ZEITRAUM_BESCHRIFTUNG` sagt auf einer
  Abschlagsrechnung „Voraussichtlicher Leistungszeitraum“ (UStAE 14.8), und
  eine Vorlage, die fest „Leistungszeitraum“ schriebe, wäre dort falsch.
- **Was an der Rechnungsart hängt, entscheidet Kotlin einmal**, in den `when`
  ohne `else`, und nicht jedes Design für sich ohne Compiler. Die
  Rechnungsarten bleiben die geschlossene Menge, die jedes Design vollständig
  beantwortet.

## Warum

**Der Generator soll auch für andere Rechnungssteller taugen**, und nicht
jeder will aussehen wie der Lebenslauf des Autors. `prag` kam mit dem
Vokabular aus, das #188 für `helsinki` geschnitten hat: kein zweiter
Renderer und kein Makro am Renderer vorbei.

**Das Design gehört zum Rechnungssteller, kann aber je Kunde abweichen.** Ein
Kunde soll dauerhaft ein anderes Aussehen bekommen können als die übrigen.
Die Vorgabe bleibt deshalb in den Stammdaten, die Abweichung steht in der
Rechnungsdatei, wie `sprache` (ADR-0037) und `waehrung` (ADR-0038). Dass zwei
Rechnungen derselben Reihe verschieden aussehen, weil jemand etwas vergaß,
trifft einen Schlüssel in der Datei nicht: Die Datei bleibt liegen, und der
`rechnung`-Skill nimmt die letzte Rechnung desselben Kunden als Vorlage.

**Oben in der Rechnungsdatei, nicht unter `kunde`.** Unter `kunde` stehen
Angaben über den Kunden, die großteils als BT ins XML gehen; das Design
entscheidet über das Blatt.

**Akzentfarbe und Logo bleiben beim Rechnungssteller.** `akzentfarbe` und
`logo` stehen nur in den Stammdaten und gelten für jedes Design. Beide müssen
zueinander passen (ADR-0024, ADR-0046).

**Geprüft wird nur das Design, das gesetzt wird.** `WAEHRUNG_NICHT_IM_DESIGN`
fragt, ob das Blatt das Zeichen der Währung setzen kann. Eine
Abschlagsrechnung, die `abschlaege` übernimmt, ist schon gestellt, und beim
Absetzen spielt ihr Blatt keine Rolle. Dem Satz darf die Prüfung trotzdem
nicht still fehlen: Wie die Befunde der Rechnungsart (#105) gehen die des
Designs als Parameter in die Prüfung ein, und eine `AcceptedInvoice` entsteht
nur mit Design. `abschlaege` bekommt aus `AcceptedInvoice.checkContent` ein
eigenes Urteil ohne Design, mit dem sich nichts setzen lässt.

**Keine Regel über Dateigrenzen.** Ob ein Storno oder eine Schlussrechnung
das Design ihrer Ursprungsrechnung trägt, prüft das Programm nicht; es liest
die Ursprungsrechnung nicht.

**Die Bankverbindung steht in `prag` nur im Fuß**, auf jedem Dokument, als
Angabe des Briefbogens und nicht als Zahlungsaufforderung, wie `helsinki` mit
der IBAN in seiner Fußzeile. `\bankblock` ist in `prag` definiert und leer;
der Renderer ruft ihn weiter nur bei `requestsPayment` auf. Ob ein Dokument
zur Zahlung auffordert, zeigt dort allein der Satz zum Zahlungsziel.

**Je Rechnungsart der Inhalt, je Design und Sprache das Satzbild** (#204).
Eine Vergleichsdatei mit der ganzen Vorlage je Art änderte sich bei jeder
Änderung am Satzbild mehrfach wortgleich. Deshalb gibt es zwei Sorten:

- **Je Art und Sprache eine Inhalts-Datei**, `<art>-inhalt.tex` und
  `<art>-en-gb-inhalt.tex`: die nicht leeren Werte aus
  `InvoiceRenderer.values()`, je Wert `<<NAME>>` und darunter der Wert. Die
  Werte hängen nicht am Design, deshalb gilt eine Datei für jedes.
- **Je Design und Sprache ein Volltext** an der gewöhnlichen Rechnung, etwa
  `rechnung-erwartet.tex` und `prag-englische-rechnung-erwartet.tex`.

Wie ein Design die Makros der Werte definiert, steht wortgleich in seinem
Volltext; dass jede Art auf dem Blatt richtig erscheint, prüft das
Pflichtangaben-Netz (ADR-0039). Die Wahl in der Rechnungsdatei ändert am Satz
nichts und braucht keine eigene Vergleichsdatei.

**Die Namen sind `helsinki` und `prag`** (#324). Frühere Namen nimmt das
Programm nicht an, auch nicht mit Warnung: Eine Zuordnung müsste der Code
dauerhaft mitführen, für eine Zeile, die sich einmal ändern lässt.

## Verworfen

- **Ein Schalter `--design` an `erzeuge`.** Er müsste bei jedem Aufruf richtig
  gesetzt werden, und zwei Rechnungen derselben Reihe sähen verschieden aus,
  nur weil einer ihn vergaß. Ein Kommando wechselt seine Ausgabe nicht per
  Schalter (ADR-0003).
- **Die Wahl nur in den Stammdaten**, für alle Rechnungen gleich. Siehe oben.
- **`design:` unter `kunde`.** Siehe oben.
- **Akzentfarbe oder Logo je Rechnung.** Siehe oben.
- **Beide Designs prüfen**, das der Stammdaten auch dann, wenn die Rechnung
  ein anderes wählt. Ein unbrauchbares Design in den Stammdaten hielte jede
  Rechnung auf, auch die, die es nicht setzt.
- **Ein `Design?` an der angenommenen Rechnung**, bei dem `null` „wird nicht
  gesetzt“ heißt. Der Satz müsste zur Laufzeit prüfen, was der Typ halten
  kann.
- **Ein zweiter Renderer je Design.** Er wiederholte jede Entscheidung über
  die Rechnungsarten, und die `when` ohne `else` hielten nur die Arten
  zusammen, nicht die Designs untereinander.
- **Die Bank in `prag` als dritte Fußspalte nur bei `requestsPayment`.** Auf
  dem Storno hätte der Fuß ein Loch. Ebenso ein Bankblock im Textfluss
  zusätzlich zum Fuß: Dann stünde die Bank zweimal auf dem Blatt.
- **Ein Volltext je Design und Art.** Siehe oben.
- **Die früheren Namen mit Warnung annehmen.** Siehe oben.
- Aus #188, als das Vokabular für zwei Designs geschnitten wurde:
  - **Werte als `\newcommand` statt Platzhalter.** Namensregeln, Kollisionen
    und Expansionsfallen; die Prüfungen beim Füllen wären neu zu bauen.
  - **Fertige Fußblöcke** für Anschrift, Steuer und Bank. `helsinki`
    verteilt dieselben Angaben anders auf zwei Zeilen als `prag` auf drei
    Spalten; der Renderer müsste das Design kennen.
  - **Kopfangaben als Folge aus dem Renderer.** Reihenfolge und Beschriftung
    lägen in Kotlin.
  - **Bedingungen über `\ifblank` hinaus**, siehe ADR-0042.

## Konsequenzen

- **Ein neues eingebautes Design** ist ein Ordner unter `designs/`, ein
  Eintrag in `Design.BUILT_IN`, je Sprache ein Volltext und ein Eintrag mit
  den Seitenzahlen in `PflichtangabenRun.designs`. Was im Ordner stehen muss,
  sagen ADR-0036 und der Vertrag der Designs (#622). Braucht es ein Wort, das
  das Vokabular nicht hat, ist das die Frage aus ADR-0042.
- **Jedes eingebaute Design kostet Build-Zeit**: Das Pflichtangaben-Netz
  setzt jedes Beispiel in jedem Design und jeder Sprache.
- **Die Stammdaten zu lesen löst kein Design auf.** `parseSellerConfig` und
  `loadSellerConfig` lehnen nur einen ungültigen Namen ab, keinen unbekannten;
  das tut erst, wer setzt. Ein
  Mangel der `design.yaml` fällt bei `erzeuge` deshalb nach dem Lesen der
  Rechnungsdatei auf, weiter vor der Prüfung (#674).
- **`design pruefen` ohne Namen prüft das Design der Stammdaten.** Jedes
  Beispiel setzt es im geprüften Design, auch eines, das `design` nennen
  sollte.

## Aus ADR-0041

Inhaltlich bleibt alles, was heute gilt, bis auf die Wahl. Weggefallen sind:

- **„Die Wahl per Schalter oder je Rechnung“ unter „Verworfen“.** Der
  Schalter bleibt verworfen; die Rechnungsdatei kann abweichen.
- **Die Verweise auf ADR-0017**, das ADR-0042 abgelöst hat.
- **Der Abschnitt „Aus ADR-0011“.** Er steht in ADR-0041.

Entschieden in #189 und #701, vorbereitet in #187 und #188, ausgebaut in
#204, #211, #217 und #324.
