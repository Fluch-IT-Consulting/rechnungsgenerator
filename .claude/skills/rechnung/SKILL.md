---
name: rechnung
description: >
  Legt eine neue Rechnung an: ermittelt die nächste freie Rechnungsnummer, fragt
  die fehlenden Angaben ab, schreibt die YAML-Datei und erzeugt daraus ein auf
  PDF/A-1b geprüftes PDF. Nutze diesen Skill, sobald es darum geht, eine Rechnung
  zu schreiben, zu erstellen oder eine Leistung abzurechnen – auch dann, wenn nur
  ein Kunde und ein Zeitraum genannt werden ("mach mal die August-Rechnung
  fertig") und das Wort "Rechnung" gar nicht fällt. Ebenso bei Fragen nach der
  nächsten freien Rechnungsnummer oder wenn eine bestehende Rechnung als Vorlage
  für eine neue dienen soll. Ebenso für Abschlagsrechnungen ("Abschlag auf
  Projekt X") und Schlussrechnungen, in denen bereits vereinnahmte Abschläge
  abgesetzt werden. Ebenso, wenn aus einem Bild das Logo der Rechnungen werden
  soll.
---

# Rechnung anlegen

> Alle Beispiele in dieser Datei sind erfunden. Echte Kunden-, Projekt- oder
> Firmennamen gehören nicht hierher – der Skill ist öffentlich, und ein
> Beispiel ist schnell mit echten Daten gefüllt, ohne dass es auffällt.

Verweise wie ADR-0015 oder #521 nennen die Begründung: die Entscheidungen
unter `docs/adr` und die Issues im öffentlichen Repository
`Fluch-IT-Consulting/rechnungsgenerator` auf GitHub.

## Wo die Dateien liegen

Das Ablageverzeichnis ist nicht im Skill hinterlegt, weil der Skill
öffentlich ist. Du findest es in dieser Reihenfolge:

1. Es steht in der Umgebungsvariablen `RECHNUNGEN_DIR`.
2. Ist sie nicht gesetzt, ist es die **Wurzel** über dem Arbeitsverzeichnis:
   das Arbeitsverzeichnis selbst oder der nächste Ordner darüber, der
   `.rechnungsgenerator/` enthält. Wer Claude Code in seiner Ablage startet,
   braucht also keine Variable.
3. Findet sich keines von beiden, frage nach dem Verzeichnis und weise darauf
   hin, dass es als `RECHNUNGEN_DIR` unter `env` in `~/.claude/settings.json`
   gehört.

In den Beispielen steht `$RECHNUNGEN_DIR` für dieses Verzeichnis. Ist die
Variable nicht gesetzt, setzt du den gefundenen Pfad ein.

```
$RECHNUNGEN_DIR/
  .rechnungsgenerator/
    stammdaten.yaml                   ← Firmendaten, gelten für jede Rechnung
    logo.tex                          ← optional, siehe unten
    rechnungsnummer-vergabe           ← nennt die nächste Nummer, siehe Schritt 1
  Rechnung_R26-011-beispiel.yaml      ← Quelle
  Rechnung_R26-011-beispiel.pdf       ← Ergebnis
```

Quelle und Ergebnis tragen denselben Namen und liegen nebeneinander.

Der Ordner `.rechnungsgenerator/` macht `$RECHNUNGEN_DIR` zur **Wurzel**
(ADR-0015): Der Generator findet die Stammdaten von jeder Rechnungsdatei
darunter aus, ohne `-s`. Fehlt der Ordner, sagt der Generator das und nennt
ihn – dann leg ihn an und zieh `stammdaten.yaml` samt Logo hinein, statt mit
`-s` daran vorbeizuarbeiten:

```
mkdir "$RECHNUNGEN_DIR/.rechnungsgenerator"
mv "$RECHNUNGEN_DIR/stammdaten.yaml" "$RECHNUNGEN_DIR/.rechnungsgenerator/"
```

Wie die Rechnung aussieht, wählen die Stammdaten mit `design: helsinki` oder
`design: prag` (ohne Eintrag `helsinki`, ADR-0050). Ändere das nicht in den
Stammdaten, nur weil ein Kunde anders aussehen soll: Eine Rechnungsdatei kann
mit `design:` ein anderes nennen, siehe Schritt 2. `logo:` (ADR-0046), die
Datei eines Logos neben den Stammdaten, und `akzentfarbe:` (ADR-0024), die
Farbe des Balkens in `helsinki`, gibt es nur in den Stammdaten; sie gelten für
jedes Design.

Neben den beiden eingebauten kann es eigene Designs geben, je ein Ordner unter
`designs/` neben den Stammdaten; `rechnungsgenerator design liste` zeigt sie.
Sie sind experimentell: Nach einem Update kann `erzeuge` eines ablehnen und
nennt dann, was sich geändert hat. Ein neues legst du nur an, wenn der Nutzer
es verlangt, mit `rechnungsgenerator design neu <name> --von helsinki`, und
prüfst es danach mit `rechnungsgenerator design pruefen <name>`.

Soll aus einem Bild ein Logo werden, lies [`logo.md`](logo.md): Ein Logo ist
eine TikZ-Zeichnung, keine Bilddatei, und dort steht, wie du sie anlegst und
prüfst.

## Ablauf

Bei einer **Schlussrechnung** lies vor Schritt 2
[`schlussrechnung.md`](schlussrechnung.md): Dort steht, wie die Abschläge in
die Datei kommen. Die Schritte hier gelten trotzdem.

**1. Nummer ermitteln.** Nicht selbst zählen, sondern das Skript benutzen:

```
"${CLAUDE_SKILL_DIR}/scripts/naechste-nummer.py" "$RECHNUNGEN_DIR" \
  --rechnungsdatum 2026-09-02 \
  --stammdaten "$RECHNUNGEN_DIR/.rechnungsgenerator/stammdaten.yaml"
```

Der Ordner, in dem `naechste-nummer.py` hier liegt, ist das
**Skriptverzeichnis** des Skills. `schlussrechnung.md` meint denselben Ordner,
wenn es ein Skript aufruft.

`--rechnungsdatum` ist das Datum der Rechnung, ohne Angabe heute. Es bestimmt
den Nummernkreis: Eine Rechnung vom 31.12., die erst am 2.1. geschrieben wird,
gehört ins alte Jahr. `--stammdaten` prüft die Nummer gegen
`rechnungsnummer-muster` (ADR-0045). Den Pfad schreibst du aus: Das Skript
sucht die Wurzel nicht.

Das Skript liest das Feld `nummer` jeder `.yaml` in der Ablage, auch in
Unterordnern, und lässt das **Vergabeskript** der Ablage die nächste Nummer
nennen (ADR-0031). Dateinamen zählen nicht. Nennt es auf stderr eine Datei, die
es nicht lesen konnte, sieh sie dir an, bevor du die Nummer verwendest: Ihre
Nummer ist nicht mitgezählt. Abschlags- und Schlussrechnungen zählen in
derselben Reihe wie alle anderen.

Wie es endet, entscheidet, was du tust:

- **Code 0:** Auf stdout steht die Nummer. Sie ist geprüft, nimm sie.
- **Code 3: ein Vorschlag.** Im Nummernkreis des Rechnungsdatums gibt es noch
  keine YAML-Rechnung, und auf stderr steht `Vorschlag: R27-001`. Dort können
  Rechnungen aus der Zeit vor dem Generator liegen, die das Skript nicht
  sieht. **Bestätige den Vorschlag nie selbst**, auch wenn er naheliegt. Frag
  den Nutzer, ob er in diesem Nummernkreis schon Rechnungen ohne den Generator
  geschrieben hat, etwa: „Für 2027 gibt es noch keine Rechnung in der Ablage.
  Hast du 2027 schon Rechnungen mit einem anderen Programm geschrieben? Wenn
  nicht, wäre es R27-001.“ Frag nicht bloß, ob `R27-001` passt. Mit seiner
  Antwort rufst du dasselbe noch einmal auf, mit der Nummer, die er bestätigt
  oder nennt:

  ```
  "${CLAUDE_SKILL_DIR}/scripts/naechste-nummer.py" "$RECHNUNGEN_DIR" \
    --rechnungsdatum 2027-01-11 --rechnungsnummer R27-001 \
    --stammdaten "$RECHNUNGEN_DIR/.rechnungsgenerator/stammdaten.yaml"
  ```

  Endet das mit 0, steht die Nummer auf stdout. Kann niemand antworten, etwa in
  einem Lauf ohne Nutzer, hörst du hier auf und sagst, dass die Nummer
  bestätigt werden muss.
- **Code 1: ein Abbruch.** Gib die Meldung weiter und **zähl nicht selbst**:
  Eine schon belegte Nummer, ein erschöpfter Nummernkreis und ein Widerspruch
  im Vergabeskript klärt der Nutzer. Nur einen Fall löst du selbst: ein
  Vergabeskript, das fehlt oder noch nicht ausgefüllt ist.

**Das Vergabeskript einrichten.** Fehlt
`$RECHNUNGEN_DIR/.rechnungsgenerator/rechnungsnummer-vergabe`, nennt das Skript
die Vorlage. Das ist nach einem Upgrade auch in einer Ablage so, die längst
Rechnungen hat. Dann (ist die Kopie schon da, aber nicht ausgefüllt, ab 3.):

1. Frag, wie die Rechnungsnummern aussehen, am besten an der letzten:
   `R26-012`, `2026-0042`, `RE-1042`. Und ob der Zähler je Jahr, je Monat oder
   durchlaufend zählt. Sieh dir dazu vorhandene Rechnungen in der Ablage an.
2. Kopier die Vorlage, ohne sie umzubenennen:

   ```
   cp "${CLAUDE_SKILL_DIR}/rechnungsnummer-vergabe" "$RECHNUNGEN_DIR/.rechnungsgenerator/"
   ```

3. Trag in der Kopie die zwei Zeilen `NUMMERNKREIS` und `FORMAT` ein. Die
   Vorlage zeigt in ihrem Kopf Beispiele; `%y`, `%Y` und `%m` stehen für das
   Rechnungsdatum, die Klammer in `NUMMERNKREIS` ist der Zähler, und die
   Stellenzahl ist in beiden Zeilen dieselbe:

   ```python
   NUMMERNKREIS = r"R%y-(\d{3})"
   FORMAT = "R%y-{:03d}"
   ```

4. Ruf `naechste-nummer.py` wieder auf und zeig dem Nutzer, welche Nummer
   herauskommt, bevor du sie benutzt. Ein Vorschlag geht den Weg oben.
5. Schlag `rechnungsnummer-muster` für die Stammdaten vor, wenn dort keines
   steht: aus `NUMMERNKREIS`, mit `\d{2}` für `%y` und `%m`, `\d{4}` für `%Y`
   und ohne die Klammer, also `'R\d{2}-\d{3}'`. Damit prüft der Generator
   jede Nummer, auch eine, die jemand von Hand einträgt. Trag es **erst nach
   einem Ja** ein: Die Stammdaten schreibt der Nutzer.

Die Kopie in der Ablage ändert kein Upgrade. Wer seine Nummern aus einem anderen Programm bezieht, schreibt sein eigenes
Vergabeskript; wie es aufgerufen wird, steht im Kopf der Vorlage.

**2. Angaben sammeln.** Nötig sind Kunde mit Anschrift, Leistungszeitraum und
die Positionen. Erfinde nichts davon – eine falsche Zahl auf einer Rechnung ist
teurer als eine Rückfrage.

Was du dir selbst beschaffen kannst, solltest du auch selbst beschaffen:

- **Kundenanschrift**: Steht in einer früheren Rechnung an denselben Kunden.
  Suche zuerst nach einer `.yaml` im Ablageverzeichnis; gibt es für den Kunden
  nur alte PDFs, hole die Anschrift mit `pdftotext -layout` daraus. Postleitzahl
  und Ort gehören getrennt in `plz` und `ort`, auch wenn das PDF sie anders
  ordnet, etwa `London` über `EC1A 1BB`: Wie sie auf dem Blatt stehen, wählt
  der Generator nach `land` (#521).
- **Rechnungsdatum**: heute, sofern nichts anderes gesagt wird.
- **Leistungszeitraum**: Wird ein Monat genannt ("August"), nimm den ganzen
  Monat. Frage nach, wenn gar kein Zeitraum genannt wurde.
- **Sprache** (ADR-0037): Übernimm `sprache` aus der letzten Rechnung an
  denselben Kunden; steht dort keine, ist sie deutsch, und der Schlüssel
  bleibt weg. Bei einem neuen Kunden frag nur, wenn sein Land nicht `DE` ist,
  und schlag bei `US` `en-US` vor, sonst `en-GB`. Die beiden unterscheiden
  sich auf dem Blatt nur im Datum. Bei einer englischen Rechnung schreibst
  du alles, was aufs Blatt kommt, auf Englisch: Bezeichnungen, Beschreibungen,
  Einleitung, Befreiungsgrund. Die Schlüssel und `einheit: Std.` bleiben
  deutsch. Englisch geht mit jeder `art`, jeder Steuerkategorie und mit
  Skonto. Bei AE, K und G setzt der Generator den Grund auch auf Englisch
  selbst ein – bei AE „Reverse charge“ –, schreib dafür keinen
  `steuerbefreiungsgrund`.
- **Währung** (#409, #479): Übernimm `waehrung` aus der letzten Rechnung an
  denselben Kunden; steht dort keine, ist sie in Euro, und der Schlüssel
  bleibt weg. Bei einem neuen Kunden frag nur, wenn sein Land nicht `DE`
  ist, und schlag bei `US` `USD` vor, bei `GB` `GBP`, bei `NO` `NOK`, bei
  `CH` `CHF`, sonst `EUR` – auch bei `PL`, `CZ`, `RO` und `SE`: In der EU
  geht eine Rechnung mit Reverse Charge meist in Euro. Will der Nutzer dort
  die Landeswährung, geht `PLN`, `CZK`, `RON` oder `SEK`; Forint kennt der
  Generator nicht. Die
  Währung hängt nicht an der Sprache: `de-DE` in `USD` geht ebenso wie
  `en-GB` in `EUR`. Die Bankverbindung bleibt die aus den Stammdaten,
  gleich in welcher Währung.
- **Design** (ADR-0050): Übernimm `design` still aus der letzten Rechnung an
  denselben Kunden; steht dort keines, bleibt der Schlüssel weg. Frag nicht
  danach. Setz ihn nur, wenn der Nutzer für einen Kunden ausdrücklich ein
  anderes Aussehen verlangt, und dann oben neben `sprache`, nicht unter
  `kunde`.
- **Umrechnung** (ADR-0027): Trägt eine Rechnung in einer Fremdwährung eine
  Position der Kategorie `S`, nennt sie darunter den Kurs, mit dem die
  Umsatzsteuer in Euro umgerechnet wird, und den Monat, für den er gilt:

  ```yaml
  umrechnung:
    kurs: 1.1685      # 1 € = 1,1685 $, so notiert wie beim BMF
    monat: 2026-07
  ```

  Gemeint ist der Monatsdurchschnittskurs des BMF, in der Regel für den
  Monat der Leistung; wer nach vereinnahmten Entgelten versteuert, nimmt den
  Monat der Zahlung. Den Monat prüft der Generator nicht, also frag, wenn
  keine frühere Rechnung zeigt, wie der Nutzer es hält. Den Kurs nennst du
  nie aus dem Gedächtnis: Frag danach, oder schlag ihn in der Tabelle des BMF
  nach und lass ihn bestätigen. Ohne `umrechnung` bricht der Generator ab
  (`WAEHRUNG_MIT_UMSATZSTEUER`). Eine Abschlags- oder Schlussrechnung mit
  `S` geht in Fremdwährung gar nicht
  (`WAEHRUNG_MIT_UMSATZSTEUER_AUF_DIESER_ART_NICHT_MOEGLICH`), die gehört in
  Euro. Ein Storno übernimmt `umrechnung` unverändert aus der Rechnung, die
  es aufhebt. Ohne `S` oder in Euro bleibt der Block weg
  (`UMRECHNUNG_OHNE_UMSATZSTEUER`, `UMRECHNUNG_BEI_EURO`).
- **Kundennummer**: Steht in der letzten Rechnung an denselben Kunden, dann
  übernimm sie. Sonst bleibt das Feld weg – erfinde keine, und frag nur, wenn
  der Nutzer von einer Kundennummer spricht.
- **Auftragsnummer**: die eigene, aus Angebot oder Auftragsbestätigung. Nur
  eintragen, wenn der Nutzer sie nennt oder die Rechnung auf ein Angebot mit
  Nummer zurückgeht; sonst bleibt das Feld weg. Nicht mit `kunde: referenz`
  verwechseln – das ist eine Angabe des Kunden.
- **Einleitung**: ein Satz über den Positionen, der den Anlass nennt ("Für den
  Workshop … am … in … berechnen wir Folgendes:"). Nur eintragen, wenn der
  Nutzer einen Anlass nennt oder die letzte Rechnung an denselben Kunden eine
  Einleitung hat. Dann frag, ob sie angepasst werden soll: Ein Anlass wiederholt
  sich selten wörtlich. Schreib sie als `>-`, nicht als `|`. Der Zeilenumbruch
  am Ende eines `|`-Blocks bricht den Lauf ab (`EINLEITUNG_MIT_LEERRAUM`).
- **Ansprechpartner**: Nennt die letzte Rechnung an denselben Kunden einen,
  übernimm ihn. Sonst bleibt das Feld weg, frag nicht eigens danach. Er steht
  wörtlich unter dem Kundennamen: Das Programm setzt weder "z. Hd." noch eine
  Anrede davor, und wer eine will, schreibt sie mit ("Herrn Max Beispiel").
- **Zahlungsziel**: kommt aus den Stammdaten, nur bei Abweichung angeben.
- **Skonto**: nur, was mit dem Kunden vereinbart ist. Trägt die letzte Rechnung
  an denselben Kunden `skonto` und nennt der Nutzer keines, frag, ob es weiter
  gilt. Sonst bleibt das Feld weg.

Nutze für die Rückfragen ein strukturiertes Frageformat, wenn es mehrere offene
Punkte gibt – das ist angenehmer als eine Kette von Einzelfragen.

**3. YAML schreiben** nach `$RECHNUNGEN_DIR/Rechnung_{Nummer}-{kunde}.yaml`.
Im Teil für die Nummer wird jedes Zeichen außer Buchstaben (A–Z, a–z), Ziffern,
Punkt, Unterstrich und Bindestrich zu einem Bindestrich, und Bindestriche am
Rand fallen weg, wie beim Generator: Aus `2026/0042` wird
`Rechnung_2026-0042-beispiel.yaml`. Im Feld `nummer` steht sie unverändert.
Der Kundenteil ist ein kurzer Kleinbuchstaben-Name ohne Rechtsform, wie er in den
vorhandenen Dateien schon benutzt wird – etwa `beispiel` für die
"Beispiel Software GmbH", nicht `beispiel-software-gmbh`. Bei Abschlags- und
Schlussrechnungen darf ein Suffix folgen (`Rechnung_R26-014-beispiel-schluss.yaml`),
reine Ablage-Kosmetik: Für die Vergabe zählt nur das Feld `nummer`.

**4. PDF erzeugen.**

```
rechnungsgenerator erzeuge \
  "$RECHNUNGEN_DIR/Rechnung_R26-012-beispiel.yaml" \
  -o "$RECHNUNGEN_DIR/Rechnung_R26-012-beispiel.pdf"
```

Mit `-o`, obwohl das PDF ohne es an denselben Ort käme: Eine ältere Fassung
des Programms legt es ins Arbeitsverzeichnis – ein ausdrückliches Ziel hängt
an keiner Fassung.

Ohne `-s`: Die Stammdaten findet der Generator selbst, über der Rechnungsdatei.
Meldet er, dass er keine findet, fehlt der Ordner `.rechnungsgenerator/` –
siehe oben.

Gibt es die Zieldatei schon, bricht das Kommando ab und nennt `--ueberschreiben`.
Den Schalter setzt du nur beim **Nachbessern**: Du hast genau diese Datei in
dieser Sitzung erzeugt und vorgelegt, und der Nutzer will etwas daran ändern.
Stammt die vorhandene Datei aus einer früheren Sitzung, kann sie schon beim
Kunden liegen – dann frag, bevor du etwas ersetzt. Eine verschickte Rechnung,
die falsch ist, wird storniert, nicht überschrieben (siehe *Stornorechnung*).

`--zugferd` setzt du, wenn der Nutzer eine E-Rechnung oder ZUGFeRD verlangt
oder der Kunde sie fordert; sonst bleibt es beim PDF/A-1b. Das PDF sieht gleich
aus und trägt zusätzlich das XML. Das geht mit jeder Rechnungsart, auch mit
der Schlussrechnung samt ihrer Abschläge.

Findet die Shell `rechnungsgenerator` nicht, ist das Programm nicht installiert
oder nicht im PATH. Meldet es `got unexpected extra argument` und dazu, eine
Datei `erzeuge` gebe es nicht, ist das installierte Programm älter als diese
Anleitung und kennt das Unterkommando noch nicht. Sag in beiden Fällen, was
fehlt, statt daran vorbeizuarbeiten.

Nennen die Stammdaten unter `signatur` einen Schlüssel, signiert `erzeuge` die
Rechnung mit dem Passwort aus der Umgebungsvariablen
`RECHNUNGSGENERATOR_SIGNATUR_PASSWORT`. Meldet es, dass die Variable nicht
gesetzt ist, sag dem Nutzer, dass er `RECHNUNGSGENERATOR_SIGNATUR_PASSWORT` in
der Umgebung setzen muss, in der du läufst; die Rechnung entsteht erst danach.
Das Passwort gibt der Nutzer nur seiner Umgebung, du fragst nie danach.

Das Kommando gibt `PDF/A-1b: gültig` aus, mit `--zugferd` `PDF/A-3u: gültig`,
und endet mit Exitcode 0. Bei jedem
anderen Ergebnis ist die Rechnung **nicht** fertig: Melde den Fehler, statt ihn
zu übergehen – ein ungültiges PDF/A fällt sonst erst beim Finanzamt auf.

Auch mit `gültig` und Exitcode 0 lies die Zeilen danach. Jede, die mit
`Hinweis:` beginnt, gibst du dem Nutzer weiter. Sagt ein Hinweis, dass etwas
über den Rand seiner Zeile oder Spalte steht, sieh dir das PDF an der
genannten Stelle an, bevor du es vorlegst: In einer Tabelle kann ein Betrag
über der Spalte daneben stehen. Verlangte LuaLaTeX noch einen Lauf, sieh dir
die Tabellen und die Seitenzahlen an.

**5. Vorlegen.** Zeige das PDF (`SendUserFile` oder als Bild über `pdftoppm`)
und nenne Nummer, Kunde, Zeitraum und Gesamtbetrag in einem Satz. Der Nutzer
soll die Zahlen prüfen können, ohne die Datei zu öffnen.

## Format der Rechnungsdatei

```yaml
nummer: R26-012
art: rechnung                       # optional, Vorgabe: rechnung
sprache: de-DE                      # optional, Vorgabe: de-DE; sonst en-GB oder en-US
waehrung: EUR                       # optional, Vorgabe: EUR; sonst USD, GBP, PLN, CZK, RON, SEK, NOK, CHF
datum: 2026-09-02
leistungszeitraum:
  von: 2026-08-01
  bis: 2026-08-31
auftragsnummer: A-2026-014          # optional, die eigene, aus Angebot oder Auftragsbestätigung
kunde:
  name: Beispiel Software GmbH
  ansprechpartner: Herrn Max Beispiel   # optional, Person oder Abteilung, wörtlich
  kundennummer: K-17                    # optional, Text – führende Nullen bleiben nur gequotet
  anschrift:
    strasse: Industriestraße 1
    plz: "90402"                    # Text, keine Zahl – führende Nullen bleiben; fehlt nur im Ausland ohne Postleitzahlen
    ort: Nürnberg                   # im Ausland samt Bundesstaat oder County, etwa San Francisco, CA
    land: DE                        # optional, Vorgabe DE; ISO-Code, wählt auch die Reihenfolge von PLZ und Ort
  referenz: BST-2026-0815           # optional, Referenz des Kunden (BT-10), etwa eine Leitweg-ID
einleitung: >-                      # optional, Satz über den Positionen; >- und nicht |
  Für den Workshop „Kotlin für Einsteiger“ am 04.08.2026 in Würzburg
  berechnen wir Folgendes:
positionen:
  - bezeichnung: IT-Beratungsleistungen      # Pflicht: die Art der Leistung
    beschreibung: Arbeitspaket Nord 26.3     # optional: ihr Umfang
    hinweis: Nachtrag zu Bestellung 4711     # optional: Abrechnungskontext
    menge: 86.5
    einheit: Std.                   # geschlossene Liste, siehe unten
    einzelpreis: 95.00
    rabatt: 30                      # optional, Prozent über 0 bis 100; mindert den Positionsbetrag
  # rabatt-betrag: 200.00           # ODER als Betrag, über 0,00 bis zur Basis – beides zusammen bricht ab
    ust-satz: 19                    # optional, Vorgabe 19
    steuerkategorie: S              # optional, Vorgabe S (Regelsatz)
    positions-leistungszeitraum:    # optional, nur bei Abweichung
      von: 2026-07-01
      bis: 2026-07-31
zahlungsziel-tage: 30               # optional, sonst aus den Stammdaten
skonto:                             # optional, nur rechnung und teilrechnung
  - satz: 2                         # Prozent, höchstens zwei Nachkommastellen
    tage: 10                        # ab Rechnungsdatum, vor dem Zahlungsziel
bemerkung: …                        # optional, ersetzt den Schlusssatz
```

Der Parser ist streng: Ein unbekannter Schlüssel bricht mit einer Meldung ab,
die den Tippfehler nennt. Das ist Absicht – eine stillschweigend ignorierte
Zeile wäre schlimmer. Dasselbe gilt für die geprüften Felder unten.

**Zulässige Einheiten** – EN 16931 verlangt für BT-130 einen Code aus UN/ECE
Rec. 20, deshalb ist die Liste geschlossen. Eine unbekannte Einheit bricht ab
und nennt die zulässigen:

`Std.` · `Tage` · `Wochen` · `Monate` · `Stück` · `pauschal` · `km`

**Geprüfte Kennungen in den Stammdaten**: IBAN (Prüfsumme mod 97), BIC (ISO
9362), USt-IdNr. (Länderpräfix, bei deutschen Nummern auch die Prüfziffer) und
Steuernummer (Struktur). Schreibweise mit oder ohne Leerzeichen ist egal – auf
der Rechnung erscheint immer die gruppierte Form.

## Abschlagsrechnung und Schlussrechnung

`art` sagt, worüber abgerechnet wird: `rechnung` (Vorgabe), `abschlagsrechnung`,
`schlussrechnung` oder `teilrechnung`. Der Unterschied ist keine Formsache. Wer
einen Abschlag wie eine gewöhnliche Rechnung abrechnet und später noch einmal
die Gesamtleistung, weist die Umsatzsteuer zweimal aus und schuldet sie nach
§14c Abs. 1 UStG auch zweimal.

**Abschlagsrechnung** – die Leistung ist noch nicht erbracht:

```yaml
nummer: R26-009
art: abschlagsrechnung
datum: 2026-06-15
leistungszeitraum:                  # der voraussichtliche; Monate genügen
  von: 2026-06-01
  bis: 2026-10-31
vereinnahmt-am: 2026-06-10          # nur wenn der ganze Abschlag schon da ist
kunde: …
positionen:
  - bezeichnung: Abschlag auf Projekt Nord
    beschreibung: 1. von 3 Abschlägen (30 % des Auftragswerts)
    menge: 1
    einheit: pauschal
    einzelpreis: 4000.00
```

Frage den Leistungszeitraum als *voraussichtlichen* ab; der Kalendermonat
genügt. Beim Vorlegen sagst du dazu, dass zu diesem Vorgang später eine
Schlussrechnung gehört, die den Abschlag absetzt, sobald er vereinnahmt ist.

Das PDF beschriftet den Zeitraum als voraussichtlichen und trägt den Pflichtsatz,
dass die Leistung noch aussteht und eine Schlussrechnung folgt. Prozentsätze
kennt das Format nicht: "30 % von 40.000 €" rechnest du beim Anlegen einmal aus
und schreibst den Betrag hin; woher er stammt, gehört in `beschreibung`.

`vereinnahmt-am` nur angeben, wenn der Zeitpunkt feststeht – und nur auf einer
Abschlagsrechnung. Steht er nicht fest, weglassen; **nicht schätzen**. Auf einer
anderen Rechnungsart bricht der Generator ab (dort entsteht die Steuer mit der
Leistung, nicht mit dem Geldeingang), ebenso bei einem Datum nach dem
Rechnungsdatum – dann ist der Betrag für diese Rechnung nicht vereinnahmt. Mit
`vereinnahmt-am` gilt der ganze Abschlag als vereinnahmt: Das PDF fordert dann
nichts, ohne Zahlungsziel und Bankverbindung. Ist nur ein Teil eingegangen,
weglassen.

**Schlussrechnung** – die Gesamtleistung, abzüglich der vereinnahmten
Abschläge: Ablauf, Format und Abbruchregeln stehen in
[`schlussrechnung.md`](schlussrechnung.md).

## Stornorechnung

Eine falsche Rechnung wird nicht überschrieben, sondern aufgehoben: `art:
stornorechnung` mit einer **eigenen** Nummer aus derselben Reihe, dem Bezug auf
die Ursprungsrechnung und denselben Positionen mit **negativer Menge**.

```yaml
nummer: R26-043
art: stornorechnung
datum: 2026-08-21
storniert:                          # Pflicht: welche Rechnung aufgehoben wird
  rechnungsnummer: R26-042
  rechnungsdatum: 2026-08-14
leistungszeitraum:                  # derselbe wie auf der Ursprungsrechnung
  von: 2026-07-01
  bis: 2026-07-31
kunde: …
positionen:
  - bezeichnung: IT-Beratungsleistungen
    beschreibung: Rahmenvertrag vom 01.02.2026
    menge: -86.5                    # negativ wird die Menge, nie der Einzelpreis
    einheit: Std.
    einzelpreis: 95.00
```

Übernimm die Positionen der Ursprungsrechnung unverändert und setze nur vor die
Menge ein Minus. Ebenso `sprache` und `waehrung`: Ein Storno hebt die Beträge
auf, die dastanden, in derselben Währung. Der Einzelpreis bleibt positiv: EN 16931 verbietet den
negativen Einzelpreis (BR-27), weil er offenließe, ob Gutschrift, Rabatt oder
Erfassungsfehler gemeint ist. Ein Storno über einen positiven Gesamtbetrag
bricht ab.

Das PDF nennt die Ursprungsrechnung mit Nummer und Datum im Pflichtsatz, dass
sie vollständig aufgehoben ist, und lässt Fälligkeit und Bankverbindung weg –
ein Storno fordert kein Geld, es kündigt eine Erstattung an.

Eine stornierte **Abschlagsrechnung** ist damit auch aus dem Spiel: Sie taucht
in `offene-abschlaege.py` nicht mehr als offen auf, und wird eine
Schlussrechnung storniert, sind die darin abgesetzten Abschläge wieder offen.
Das Skript sieht das, der Generator nicht – er liest beim Erzeugen eine einzige
Datei.

**Nur ganz, nicht teilweise.** Soll eine Rechnung bloß in einem Punkt berichtigt
werden, ist das eine Rechnungskorrektur, und die gibt es hier nicht. Der übliche
Weg ist: ganz stornieren und richtig neu stellen. Sprich es an, wenn das zu grob
erscheint.

## Die drei Textfelder einer Position

Sie bilden ab, was EN 16931 unterscheidet – und zwar danach, *worüber* der Text
spricht. Das kostet beim Schreiben nichts (nur `bezeichnung` ist Pflicht),
erspart aber später das Raten beim ZUGFeRD-Export.

| Feld | EN 16931 | Frage, die es beantwortet |
|---|---|---|
| `bezeichnung` | BT-153 | Wie heißt die Leistung? |
| `beschreibung` | BT-154 | Was umfasst sie? |
| `hinweis` | BT-127 | Was ist zur Abrechnung anzumerken? |

Im PDF stehen `beschreibung` und `hinweis` als zweite Zeile unter der
Bezeichnung, klein und gedämpft.

§14 Abs. 4 Nr. 5 UStG verlangt „Umfang und Art der sonstigen Leistung" – die
**Art** gehört in `bezeichnung`, der **Umfang** in `beschreibung`. Ein reines
Projektkürzel als Bezeichnung erfüllt das nicht; es sagt einem Prüfer nicht, was
geleistet wurde. Nennt der Nutzer nur ein Kürzel, ergänze die Art der Leistung
von dir aus und sage, dass du es getan hast.

## Steuerkategorien

Jede Position trägt eine Kategorie (EN 16931 BT-151); ohne Angabe `S`. Der
ermäßigte Satz von 7 % ist ebenfalls `S` – die Kategorie sagt nicht, wie hoch
besteuert wird, sondern ob.

| Code | Bedeutung | verlangt |
|---|---|---|
| `S` | Regelsatz | Satz > 0 |
| `Z` | Nullsatz | Satz 0 |
| `E` | steuerbefreit | Satz 0 **und** `steuerbefreiungsgrund` |
| `AE` | Steuerschuldnerschaft des Leistungsempfängers | Satz 0, USt-IdNr. des Kunden |
| `K` | innergemeinschaftliche Lieferung | Satz 0, USt-IdNr. des Kunden |
| `G` | Ausfuhrlieferung | Satz 0 |
| `O` | nicht steuerbar | Satz 0 **und** `steuerbefreiungsgrund` |

Bei `AE`, `K` und `G` setzt der Generator den vorgeschriebenen Wortlaut selbst
ein; bei `E` und `O` hängt er vom Befreiungstatbestand ab und muss angegeben
werden. Die Regeln werden beim Rechnen geprüft – eine widersprüchliche Rechnung
entsteht gar nicht erst als PDF.

## Bestätigungsabfrage vor einer Rechnung ohne Umsatzsteuer

Bevor ohne Umsatzsteuer abgerechnet wird, muss die USt-IdNr. des Kunden geprüft
und die Prüfung dokumentiert sein. Der Generator bricht sonst ab – bei
Kategorie `K` immer, bei `AE` dann, wenn der Kunde in einem *anderen*
EU-Mitgliedstaat sitzt:

```yaml
kunde:
  name: Beispiel Software GmbH
  anschrift: {strasse: Ringstraße 1, plz: "1010", ort: Wien, land: AT}
  umsatzsteuer-id: ATU12345678
  ust-id-geprueft:
    am: 2026-08-28
    verfahren: qualifiziert          # oder: einfach
    nachweis: BZSt-Protokoll 2026-08-28-4711
```

Wenn der Nachweis fehlt, **erfinde ihn nicht**. Sag dem Nutzer, dass die Abfrage
beim BZSt oder über VIES ansteht, und warte auf Datum und Protokollnummer. Ein
ausgedachter Nachweis wäre schlimmer als gar keine Rechnung.

Bei einer inländischen Steuerschuldumkehr (§13b Abs. 2, etwa Bauleistungen)
verlangt der Generator nichts: Das BZSt bestätigt ausländische Nummern, für die
eines deutschen Kunden gibt es diese Abfrage nicht.

Bei Kunden außerhalb der EU (Schweiz, UK, …) verlangt der Generator ebenfalls nichts –
VIES deckt nur Mitgliedstaaten ab. Er gibt dann einen Hinweis aus, dass für die
Akte ein anderer Nachweis der Unternehmereigenschaft nötig ist. Gib diesen
Hinweis weiter.

## Was dieser Weg noch nicht kann

Sprich es an, wenn einer dieser Fälle auftaucht, statt etwas Falsches zu bauen:

- **Skonto auf Abschlags-, Schluss- und Stornorechnungen**: bricht ab. Auf dem
  Blatt steht außerdem nur die Bedingung, nie ein Skontobetrag.
- **Ein Nachlass auf die ganze Rechnung** (EN 16931 BG-20) und ein Bonus: kein
  Feld vorhanden. Den Rabatt gibt es nur auf der Position, als Satz oder als
  Betrag, und nie beides auf einer Position.
- **Rechnungskorrektur**: Eine Rechnung teilweise berichtigen, statt sie ganz
  zu stornieren, geht nicht. Das Storno gibt es (siehe oben), die Korrektur
  nicht.
- **Überzahlung einer Schlussrechnung**: Ein negativer Restbetrag bricht ab,
  statt eine Erstattung auszuweisen. Zurückgezahlt wird außerhalb des
  Generators, oder der zu hohe Abschlag wird storniert.
- **Teilvereinnahmung**: Kam auf einen Abschlag nur ein Teil des Geldes, stimmen
  die Steueranteile im Block des Generators nicht; er gilt nur für den vollen
  Betrag.
- **Gegenprüfen**: Ob der Block einer bestehenden Schlussrechnung noch zu den
  Abschlagsrechnungen passt, prüft bisher niemand. Beide Fälle sind erwogen,
  aber vertagt, siehe `docs/notizen/2026-09-10-datenherkunft-der-schlussrechnung.md`.
