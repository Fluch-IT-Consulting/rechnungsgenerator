# Rezeptbuch

Was ein Umbau nach Code Health in dieser Codebasis gelehrt hat. Ein Eintrag
nennt:

- **Befund** in der Benennung von CodeScene, wie ihn `code_health_review`
  meldet
- **Bedingungen**: woran man erkennt, dass er greift
- **Grenzen**: wo er nicht greift oder was er nicht schafft
- **Mechanismus**: wie der Umbau geht
- **Beleg**: Issue oder Pull Request, Datei, Wert vorher und nachher

Neue Einträge kommen mit dem Pull Request des Umbaus, der sie gefunden hat
(ADR-0032).

## Rezepte

### Abschnitte als Funktionen

- **Befund:** Complex Method, Large Method, Bumpy Road
- **Bedingungen:** Eine Funktion tut mehrere Dinge nacheinander, und die
  Abschnitte stehen schon da – als Kommentar, als Leerzeile, als Vorschrift
  über einer Gruppe von Prüfungen – oder als Zweige eines `when`, die je
  für sich entscheiden. Kein ADR legt den Rumpf fest; verlangt eines nur das
  äußere `when`, ziehen die Rümpfe seiner Zweige trotzdem um.
- **Grenzen:** Lesen mehrere Abschnitte dieselben Werte von weiter oben, gilt
  zusätzlich „Geteilte Werte als kleine Klasse“. Was nach dem Herausziehen
  bleibt, etwa eine Schleife mit Auswertung, kann die Komplexität auf genau 9
  halten; siehe „Komplexität 9 ist noch ein Befund“. Eine Kette aus `?.`,
  `takeIf` und `let` herauszuziehen senkt die Komplexität nicht. Ein
  herausgezogener Abschnitt kann selbst zum Befund werden: Trägt er eine
  Kette aus `if`/`elif`, deren Zweige eigene Bedingungen haben, ziehen deren
  Rümpfe im selben Schritt um, sonst sinkt der Wert zuerst.
- **Mechanismus:** Jeder Abschnitt wird eine private Funktion, deren Name
  sagt, was sie tut oder prüft. Die Rümpfe werden verschoben, nicht
  umgeschrieben; ein Kommentar zieht mit seiner Zeile um. Begründet er die
  Reihenfolge, bleibt er beim Aufruf, denn dort würde man sie ändern. Die
  alte Funktion liest sich danach als Folge von Aufrufen. Ein lokaler Wert,
  der in einer Zeile aus dem Parameter folgt (`val customer =
  invoice.customer`), zieht in jede Funktion mit, die ihn liest; der Pfad
  statt seiner änderte die Meldungszeile und machte sie zu lang. Wird der
  Rumpf einer Schleife die Funktion je Element, wird aus `return@forEach`
  ein `return@buildList`: Ein bloßes `return` lässt Kotlin im
  Ausdrucksrumpf `= buildList { … }` nicht zu.
- **Beleg:**
  - #578, `generate/typesetting/LatexCompiler.kt`: `compile` prüft, schreibt
    und setzt; die ersten beiden wurden `requirePlainFileNames` und
    `writeSources`. 8.97 → 9.09, `compile` von `cc = 16` auf `cc = 9`.
  - #580, `generate/typesetting/Pflichtangaben.kt` (Test): `Sheet.verify` mit
    191 Zeilen und `cc = 33` ruft je Vorschrift eine Funktion, von
    `verifyParties` bis `verifyFollowingPages`. 8.17 → 9.68; Complex Method,
    Large Method, Bumpy Road und Complex Conditional sind weg.
  - #584, `core/rules/TaxCategoryRules.kt`: `check` mit `cc = 16` und
    `LoC = 81` setzt drei Funktionen zusammen; die Prüfungen je Position
    teilen sich auf `vatRate` und `exemptionReason` auf. 9.25 → 10.0, mit der
    benannten Bedingung von `BEFREIUNGSGRUND_FEHLT`.
  - #585, `core/rules/VatIdCheckRules.kt`: `hints` mit `cc = 10` setzt
    `euListAge`, `noVies` und `existingCheck` zusammen; die letzte nimmt die
    vorhandene Abfrage. 9.38 → 10.0, mit der benannten Bedingung
    `outsideEu`. `customer` steht in zwei der Funktionen je einmal.
  - #588, `generate/typesetting/LatexCompiler.kt`: Die Schleife der Läufe aus
    `compile` wird `typeset`. 9.09 → 9.38, Complex Method (`cc = 9`) ist weg;
    weiter ging es mit „Geteilte Werte als kleine Klasse“.
  - #589, `generate/GenerateCommand.kt`: `run` mit `cc = 25` ruft
    `validator`, `protectedTarget`, `requireValidPdfA`, `copyToTarget`,
    `report` und `openIfAsked`. 9.31 → 10.0; keine Funktion braucht mehr als
    vier Argumente, die kleine Klasse war nicht nötig. Der Logo-Zusatz,
    `config.logo?.takeIf { … }?.let { … }.orEmpty()`, ließ `cc = 18` stehen
    und blieb in `run`. „Geprüft vor dem Satz“ stand am Überschreibschutz und
    steht jetzt über `protectedTarget()`.
  - #592, `core/values/Unit.kt`: `nameFor` behält das `when` über `Language`
    ohne `else` (ADR-0037) und ruft je Zweig `germanName` oder
    `englishName`; die inneren `when` zogen unverändert um. 9.51 → 10.0,
    Complex Method (`cc = 12`) und Bumpy Road (`bumps = 2`) sind weg.
  - #594, `core/rules/FinalInvoiceRules.kt`: `prepayments` mit `cc = 11`
    setzt `duplicates` und je Abschlag `prepaymentFindings` zusammen; die
    beiden `return@forEach` wurden `return@buildList`. 9.68 → 10.0.
  - #595, `setup/SetupCommand.kt`: `run` mit `cc = 11` ruft
    `requireFolderFree` und `writeTemplate`; Ausgabe und Hinweis blieben in
    `run`. 9.68 → 10.0.
  - #596, `core/rules/ItemRules.kt`: `check` mit `cc = 9` behält
    `KEINE_POSITION` und die Schleife und ruft je Zeile `lineFindings`; das
    `when` über `Discount` musste nicht eigens heraus. 9.68 → 10.0.
  - #597, `xml/XmlCommand.kt`: `run` mit `cc = 10` liest, ruft `judge` und
    `write` und bricht dazwischen ab; weiter mit „Geteilte Werte als kleine
    Klasse“. 9.68 → 10.0.
  - #599, `core/model/InvoiceType.kt`: zweiter Beleg für die Zweige eines
    `when`, mit vertauschten Rollen: `servicePeriodLabel` behält das `when`
    über die Rechnungsart und ruft `originalPeriodLabel` oder
    `ownPeriodLabel`. 9.84 → 10.0, Bumpy Road (`bumps = 2`) ist weg.
  - #603, `.claude/skills/rechnung/scripts/offene-abschlaege.py`, der erste
    Beleg in Python: `main` mit `cc = 40` und `LoC = 104` ruft
    `read_archive`, `Archive.split_final_invoices`,
    `customer_prepayment_invoices` und je Abschlag `Archive.check_currencies`
    und `Archive.is_open`. Die vier `continue` wurden `return`, die Zeile auf
    stdout blieb in `main`, ebenso die Schlussmeldung, an der kein Befund
    stand. Die Grenze: `Archive.add` allein kam auf `cc = 14` und
    `bumps = 2`, 7.88 → 7.80; mit `add_final_invoice` und `add_cancellation`
    8.24. Fertig 10.0.
  - #607, `.claude/skills/rechnung/scripts/naechste-nummer.py`: `allocate`
    mit `cc = 10` ruft `run_allocator` und `read_number`; das `try` um den
    Aufruf wurde `return subprocess.run(…)`. Complex Method war schon nach
    dem ersten Schritt weg, 9.09 → 9.38; Overall Code Complexity blieb,
    siehe „Mittelwert über die Funktionen“.
  - #609, `naechste-nummer.py`: `taken_numbers` ruft je Datei
    `read_invoice`, benannt und geformt wie in `offene-abschlaege.py`; aus
    dem `continue` wurde `return None`. `next_number` beginnt mit
    `allocator_of`, den Vorbedingungen der Ablage. 9.38 → 10.0, Overall Code
    Complexity ist weg.

### Benannte Bedingung

- **Befund:** Complex Conditional
- **Bedingungen:** Ein `if` fragt drei oder mehr Glieder mit zwei
  Operatoren, und ein Teil davon hat eine eigene Bedeutung, etwa die Frage
  nach der Rechnungsart oder nach dem Bereich eines Werts.
- **Grenzen:** Ein Prädikat auf `InvoiceType` ist es nicht: Für zwei Regeln
  mit derselben Kombination hat #151 das abgelehnt, und ADR-0009 will die
  Antworten je Eintrag. Ein gemeinsamer Wert für zwei Regelgruppen fiele
  darunter; jede Datei benennt ihren Teil selbst.
- **Mechanismus:** Ein lokaler `val` nimmt den Teil auf, und sein Name sagt,
  was er bedeutet, nicht wie er gebaut ist. Das `if` liest sich dann mit
  einem Operator. Die Glieder behalten ihre Reihenfolge, damit `&&` und `||`
  wie vorher abbrechen. Hängt der Teil nicht an der Schleife, steht der
  `val` vor ihr. Begründet ein Kommentar ein Glied, das in den `val` zieht,
  steht er am `val`.
- **Beleg:**
  - #584, `core/rules/TaxCategoryRules.kt`: `reasonMissing` für
    `BEFREIUNGSGRUND_FEHLT`, im selben Umbau wie „Abschnitte als
    Funktionen“.
  - #585, `core/rules/VatIdCheckRules.kt`: `outsideEu`, ebenso.
  - #598: `serviceRendered` in `core/rules/PlausibilityHints.kt`
    (`RECHNUNG_SPAET`) und in `core/rules/ServicePeriodRules.kt`
    (`ZEITRAUM_NACH_RECHNUNGSDATUM`, vor dem `forEach`, samt Kommentar zu
    #151), `outOfRange` in `core/rules/SkontoRules.kt`
    (`SKONTOSATZ_UNGUELTIG`). Alle drei 9.68 → 10.0.

### Geteilte Werte als kleine Klasse

- **Befund:** vermeidet Excess Number of Function Arguments, das sonst nach
  „Abschnitte als Funktionen“ auftaucht; senkt Primitive Obsession und String
  Heavy Function Arguments, wenn die geteilten Werte Strings sind
- **Bedingungen:** Mehrere herausgezogene Funktionen brauchen dieselben Werte,
  die vorher einmal oben in der Funktion entstanden.
- **Grenzen:** Geöffnet wird die Klasse in einem Blockrumpf, sonst greift die
  Messfalle „Ausdrucksrumpf mit Lambda“. Ein Smart Cast über eine lokale
  Boolesche (`val warning = x != null && …`, danach `x.f()`) trägt keine
  Funktionsgrenze. Die Klasse trägt den Wert dann nur, wenn er gilt
  (`x?.takeIf { warning }`), und der Aufrufer fragt `!= null`; ein `!!`
  behauptete nur, was der Compiler vorher bewies.
- **Mechanismus:** Eine private Klasse bündelt die Werte und entsteht einmal;
  jede Funktion nimmt nur sie und öffnet sie mit
  `fun f(facts: Facts) { with(facts) { … } }`. Lesen die Funktionen nur die
  Werte der Klasse, werden sie ihre Funktionen ohne Argumente. In Python ist
  die Klasse eine `dataclass` mit `field(default_factory=…)`, und die
  Funktionen werden ihre Methoden. Eine Closure, die einen Wert der äußeren
  Funktion fortschreibt, wird Feld und Methode.
- **Beleg:**
  - #580, `Pflichtangaben.kt` (Test): `Facts` trägt `words`, `spelling` und
    die Werte, die die Folgeseiten von weiter oben brauchen. Die
    Parameterliste stattdessen steht unter „Fehlschläge“.
  - #588, `generate/typesetting/LatexCompiler.kt`: `Pass(jobName, log)` ist,
    was `typeset` zurückgibt; `errorReport`, `overflowReport`,
    `missingCharactersReport` und `overflowHint` sind seine Funktionen. 9.38
    → 9.68, Primitive Obsession ist weg; String Heavy Function Arguments
    steht mit 47 % statt 63 %, über der Schwelle von 39 %.
  - #597, `xml/XmlCommand.kt`: `judge` gibt `Verdict(checked, reasons,
    pdfAWarning)` zurück, `run` öffnet es mit `with(judge(…)) { … }` im
    Blockrumpf. `pdfAWarning` ersetzt den Smart Cast über `pdfAIsWarning`.
    9.68 → 10.0.
  - #603, `offene-abschlaege.py`: `Archive` trägt die Tabellen der Ablage,
    die vier Abschnitte von `main` lasen. Aus der Closure
    `check_cancellation_currency` mit ihrem `reported_cancellations` wurden
    Methode und Feld. Keine Funktion nimmt mehr als drei Argumente.

### Werttyp statt String

- **Befund:** String Heavy Function Arguments, Primitive Obsession
- **Bedingungen:** Ein `String`-Argument trägt einen Wert, für den es im
  Bereich schon einen Werttyp gibt, etwa einen Namen, den eine `value class`
  prüft und normalisiert.
- **Grenzen:** Nur ein Typ, den es schon gibt und der für den Wert gilt;
  einen eigens zu erfinden, um unter die Schwelle zu kommen, ist Kosmetik.
  Liest das Companion des Typs ein Objekt, das beim Laden den Typ braucht,
  läuft die Initialisierung im Kreis.
- **Mechanismus:** Die Parameter nehmen den Werttyp; wer nur einen `String`
  hat, wandelt am Rand (`DesignName.of(…)`).
- **Beleg:** #674, `core/model/YamlLoader.kt`: `parseDesignManifest`,
  `loadBuiltInManifest` und `decodeDesignManifest` nahmen den Designnamen
  als `String`, 10.0 → 9.68 (43 %); mit `DesignName` 10.0.
  `DesignName.HELSINKI` las `Design.HELSINKI.name` und nennt den Namen jetzt
  selbst.

### Prüfungen zählen

- **Befund:** jeder; das Rezept sichert den Umbau, nicht den Wert
- **Bedingungen:** Der Umbau verschiebt Prüfungen – im Netz selbst, also im
  Testcode, oder im Hauptcode, wo nicht jede Prüfung einen eigenen Test hat.
  Ein Netz, das beim Verschieben eine Prüfung verliert, bleibt grün.
- **Grenzen:** Gezählt wird der Quelltext. Eine Prüfung, die zwar aufgerufen
  wird, aber nie greift, findet nur der eingebaute Fehler. Der findet nur,
  was ein Test fragt: Ein geänderter Wortlaut bleibt grün, wo der Test nur
  die Pfade in der Meldung sucht. Bleibt das Netz grün, einen Fehler an
  dem einbauen, was der Test hält, und die Lücke im Bericht nennen.
- **Mechanismus:**
  1. Vor dem ersten Schritt die Aufrufe jeder Prüffunktion in der Datei
     zählen (`grep -c`), danach noch einmal: Die Zahlen sind gleich.
  2. Die Prüfzeilen von alt und neu nebeneinanderlegen (`diff`).
  3. Je einen Fehler absichtlich einbauen, vorn und hinten in dem, was
     verschoben wurde: Das Netz wird rot, mit der erwarteten Meldung.
  4. Dieselbe Zahl von Tests vorher und nachher.
- **Beleg:** #580, `Pflichtangaben.kt` (Test): `shows(` 46, `lacks(` 12,
  `showsOnPage(` 19, `lacksOnPage(` 2, `withClue(` 12, vorher wie nachher.
  Rot wurde das Netz mit unsichtbarem Leistungszeitraum vorn und ohne
  Rechnungsnummer im Kopf der Folgeseiten; 1079 Tests mit altem und neuem
  Stand (PR #581).
  #595, `SetupCommand.kt`: Im Zweig `DanglingLink` blieb „und das fehlt“
  statt „und das gibt es nicht“ grün; rot wurde das Netz erst ohne das Ziel
  des Links in der Meldung.
  #603, `offene-abschlaege.py`: `print(` 13 und `file=sys.stderr` 12 vorher
  wie nachher; aus den vier `continue` wurden `return`. Drei Meldungen ohne
  Test bekamen vorher einen, in eigenem Commit. Rot wurde das Netz ohne die
  Warnung zur unlesbaren Datei vorn und mit „mehrfach abgesetzt“ erst ab drei
  Schlussrechnungen hinten; 994 Tests mit `-PohneToolchain`.
  #607, `naechste-nummer.py`: `raise Refusal(` 9, `print(` 5,
  `file=sys.stderr` 3 und `continue` 1 vorher wie nachher, `return` 11 → 13
  mit den Rückgaben der neuen Funktionen. Drei Ausgänge von `allocate` ohne
  Test bekamen vorher einen. Rot wurde das Netz vorn ohne die belegten
  Nummern auf stdin, mit 12 von 28 Tests, und hinten ohne die Prüfung auf
  genau eine Zeile; 997 Tests mit `-PohneToolchain`.
  #609, `naechste-nummer.py`: `raise Refusal(` 9, `print(` 5 und
  `file=sys.stderr` 3 vorher wie nachher, `continue` 1 → 0, `return`
  13 → 16. Zwei Ausgänge ohne Test bekamen vorher einen. Rot wurde das Netz
  ohne die Warnung in `read_invoice` und ohne die Prüfung auf das
  Vergabeskript in `allocator_of`, je mit zwei Tests; 999 Tests mit
  `-PohneToolchain`.

## Messfallen

### Ausdrucksrumpf mit Lambda

- **Befund:** Global Conditionals, obwohl die Bedingungen in einer Funktion
  stehen
- **Bedingungen:** Eine Funktion hat einen Ausdrucksrumpf mit Lambda,
  `private fun Sheet.verifyX(facts: Facts) = with(facts) { … }`. Der
  Kotlin-Parser von CodeScene sieht darin keinen Funktionsrumpf; Komplexität
  je Funktion misst er dort nicht, und der Wert der Datei stimmt nicht.
- **Grenzen:** Nicht jedes Lambda: `fun check(…) = buildList { … }` misst er
  als Funktion, ebenso einen Ausdrucksrumpf ohne Lambda wie
  `= when (this) { … }`. Belegt ist die Falle nur für `= with(…)`.
- **Mechanismus:** Blockrumpf, `fun f(facts: Facts) { with(facts) { … } }`.
  Taucht nach einem Umbau Global Conditionals auf, zuerst nach `= with(` und
  ähnlichen Ausdrucksrümpfen suchen.
- **Beleg:** #580, `Pflichtangaben.kt` (Test): mit Ausdrucksrumpf 9.09, der
  fertige Stand mit Blockrumpf 9.68 (PR #581). Die Grenze: #584,
  `TaxCategoryRules.kt`, `check` als `= buildList { … }` mit `cc = 16`
  gemessen; danach nannte der Befund die herausgezogene
  `exemptionReason`, ebenfalls ein `= buildList { … }`.
  #592, `Unit.kt`: `germanName` und `englishName` als `= when (this)`,
  10.0 ohne Befund.

### Komplexität 9 ist noch ein Befund

- **Befund:** Complex Method mit `cc = 9`
- **Bedingungen:** CodeScene verlangt für Kotlin und Python eine Komplexität
  *unter* 9. Ein Umbau, der auf genau 9 kommt, lässt den Befund stehen.
- **Mechanismus:** Den Schritt nicht für fertig halten, weil die Zahl die
  Grenze erreicht hat. Weg ist der Befund erst bei 8.
- **Beleg:** #578, `LatexCompiler.kt`: `compile` von `cc = 16` auf `cc = 9`,
  der Befund blieb, 9.09 (PR #579). Ebenso `InvoiceRenderer.value` unter
  „Bleibende Befunde“.

### Mittelwert über die Funktionen

- **Befund:** Overall Code Complexity, neu nach einem Schritt aus
  „Abschnitte als Funktionen“ oder schon vorher neben Complex Method
- **Bedingungen:** Gemessen wird die mittlere Komplexität aller Funktionen
  der Datei. Mit fünf Funktionen und höherem Mittelwert fehlte er, mit
  sieben kam er; ob er eine Mindestzahl von Funktionen braucht, ist nicht
  gemessen. Er kostet viel: 9.66 → 9.09.
- **Grenzen:** Er geht nicht sicher mit Complex Method. Ein herausgezogener
  Abschnitt nimmt seine Komplexität mit, die Summe bleibt fast gleich; der
  Mittelwert sinkt über die Zahl der Funktionen, und dabei zählt eine
  herausgezogene wie eine leere. Trugen andere Funktionen den Mittelwert,
  bleibt er stehen, wenn die alte Funktion unter 9 ist.
- **Mechanismus:** Weiterbauen, bis die alte Funktion unter 9 ist. Jede
  weitere Funktion mit kleiner Komplexität senkt den Mittelwert; eine eigens
  dafür geschriebene ist Kosmetik und kein Umbau.
- **Beleg:** #589, `GenerateCommand.kt`: Mit `report` und `openIfAsked` als
  sechster und siebter Funktion kam der Befund, `run` stand bei `cc = 9`.
  Mit `validator` als achter und `run` bei 8 war er weg, 10.0. Ein Versuch
  im Arbeitsbaum trennte beides: `run` bei 9 und eine leere achte Funktion,
  9.68, nur noch Complex Method.
  #603, `offene-abschlaege.py`: kam mit dem ersten Schritt, als `main` bei
  `cc = 24` stand, und ging erst mit dem dritten, der `main` ohne Befund
  ließ; dazwischen 8.24 und 8.78.
  #607, `naechste-nummer.py`: stand vorher neben Complex Method und blieb,
  als `allocate` von `cc = 10` auf einen Aufruf kam, 9.09 → 9.38. Versuche
  im Arbeitsbaum: eine leere Funktion dazu 9.38, zwei leere 10.0; ebenso
  `read_yaml` aus `taken_numbers` allein 9.38 und mit `allocator_of` aus
  `next_number` 10.0. Der Befund blieb im Bericht, das Issue schloss eigens
  dafür geschriebene Funktionen aus.
  #609, `naechste-nummer.py`: dieselben zwei Abschnitte, 9.38 → 10.0. Sie
  galten nicht als Kosmetik, weil jeder einen Grund ohne die Messung hat:
  `read_invoice` folgt dem Nachbarskript, `allocator_of` bündelt die
  Vorbedingungen der Ablage.
  #706, `generate/GenerateCommand.kt`: `validator()` wurde eine Eigenschaft
  `by lazy`, damit `signed` mit vier Argumenten auskam. Mit `openSigningKey`,
  `signed` und den neuen Zweigen in `run` und `report` 10.0 → 9.38; wieder
  eine Funktion, die `signed` selbst ruft, 10.0. Eine Eigenschaft `by lazy`
  zählt nicht als Funktion.

### Mindestmaß für String Heavy Function Arguments

- **Befund:** String Heavy Function Arguments, der kommt oder geht, ohne
  dass sich der Anteil der Strings ändert
- **Bedingungen:** Gemeldet wird er erst, wenn die Datei mindestens 7
  Funktionen und zusammen mindestens 12 Argumente hat, und dann ab einem
  Anteil von 39 %. Eine Funktion ohne Argumente zählt bei den 7 mit.
  Lokale Funktionen einer Kotest-Spezifikation zählen, der Konstruktor einer
  lokalen `data class` nicht.
- **Grenzen:** Ausgemessen an Kotlin-Dateien aus einzeiligen Funktionen und
  an einem Test. Die Schwelle liegt zwischen 38.5 % und 39.3 %. Primitive
  Obsession hat ein eigenes Mindestmaß, siehe dort.
- **Mechanismus:** Taucht der Befund nach einem Schritt auf, zuerst
  Funktionen und Argumente zählen. Hat der Schritt die Datei über eine der
  beiden Grenzen gehoben, ist der Befund nicht neu, er war vorher nur
  unsichtbar. Eine Funktion zu streichen oder einzufügen, um unter oder über
  das Mindestmaß zu kommen, ist Kosmetik und kein Umbau.
- **Beleg:** Messung vom 29.11.2026 (#611), jede Datei mit
  `code_health_review`:
  - 3 Funktionen mit 12 String-Argumenten und 6 mit 24: kein Befund; 7 mit
    12: Befund. 8 Funktionen mit 11 String-Argumenten: kein Befund; 11 mit
    12: Befund. 6 Funktionen mit 12 Argumenten und eine ohne: Befund.
  - Anteil bei 13 und 20 Funktionen: 40 % und 46 % Befund, 38 % und 35 %
    nicht. Bei 28 Funktionen 39 % Befund, aus der Messung zu Primitive
    Obsession (#613).
  - `NaechsteNummerSkriptTest.kt` (Test): vor #564 3 Funktionen, 6
    Argumente, 50 %, 10.0; seit #564 8 Funktionen, 13 Argumente, 54 %,
    9.68. Im Arbeitsbaum ohne `folder` 7 Funktionen, 12 Argumente, 58 %:
    9.68; ohne `runScript` 7 Funktionen, 11 Argumente, 55 %: 10.0.

### Mindestmaß für Primitive Obsession

- **Befund:** Primitive Obsession, der kommt oder geht, ohne dass sich der
  Anteil primitiver Argumente ändert
- **Bedingungen:** Gemeldet wird er erst, wenn die Datei mindestens 7
  Funktionen und mindestens 11 Argumente primitiven Typs hat, und dann bei
  einem Anteil über 30 % aller Argumente. Eine Funktion ohne Argumente zählt
  bei den 7 mit, wie bei String Heavy Function Arguments. Primitiv sind
  `String`, `Int`, `Long`, `Double`, `Boolean` und `Char`, auch als
  `vararg`, nicht aber `List<String>`, `BigDecimal`, `LocalDate` oder `Any`.
  Der Anteil zählt Argumente, auch wenn die Meldung von „functions“ spricht.
- **Grenzen:** Ausgemessen an Kotlin-Dateien aus einzeiligen Funktionen.
  Eine Datei aus Strings trägt oft beide Befunde, dann 9.38 statt 9.68.
- **Mechanismus:** Wie beim Mindestmaß für String Heavy Function Arguments:
  zuerst Funktionen und primitive Argumente zählen. Eine Funktion, ein
  Argument oder ein Allerweltstyp wie `List<String>`, nur um unter das
  Mindestmaß zu kommen, ist Kosmetik.
- **Beleg:** Messung vom 29.11.2026 (#613), jede Datei mit
  `code_health_review`:
  - 10 Funktionen mit je einem `String`: kein Befund; 11: Befund. 10
    `String` neben 5 `Path`, 67 %: kein Befund, wohl aber String Heavy
    Function Arguments. 6 Funktionen mit 12 `String`: kein Befund; dazu
    eine ohne Argumente: Befund.
  - Je 12 Funktionen mit einem Argument: Befund für `String`, `Int`,
    `Long`, `Double`, `Boolean` und `Char`, keiner für `List<String>`,
    `BigDecimal`, `LocalDate` und `Any`.
  - Anteil, 11 bis 15 `String` neben `Path`: 31.4 %, 30.6 % und 30.2 %
    Befund; 30.0 %, 29.7 % und 25 % nicht.
  - 11 Funktionen mit je einem `String` und einem `Path`: gemeldet als
    50 %.
  - #677, `pdf/sheet/MandatoryDetails.kt`: Auf `main` stand die Datei mit
    12 primitiven von 40 Argumenten genau auf 30.0 %, 10.0. Der Helfer
    `wholeOnSomePage(detail: String, vararg spellings: String)` hob sie auf
    14 von 42, gemeldet als 33 %, 9.68. Mit `expect(condition, detail, kind,
    expected)` statt `expect(condition, gap)` waren es 15 von 44, gemeldet
    als 34 %. Der Befund blieb: Den Helfer aufzulösen hätte dieselben drei
    Zeilen an sechs Stellen wiederholt, nur um unter die Schwelle zu kommen.
  - #706, `generate/GenerateCommandTest.kt` (Test): Drei lokale Helfer mit
    je einem `String`, dem Eintrag unter `signatur` und zwei Dateinamen,
    hoben die Datei von 10 primitiven unter 16 Argumenten auf 12 unter 19,
    62.5 % und 63.2 % nach `analyze_change_set`; 9.38 → 9.09. Eine eigene
    Zählung der Argumente kam auf weniger: CodeScene zählt mehr mit. Der
    Befund blieb: Die Strings sind der passende Typ.

### Dateien ohne Wert

- **Befund:** keiner – `Could not determine Code Health score.`
- **Bedingungen:** Fast immer hat die Datei keine benannte Funktion:
  Kotest-Spezifikationen aus Lambdas, reine Daten-, Enum- oder
  Sealed-Deklarationen. Ausnahmen ohne bekannten Grund sind
  `toolchain/process/ProcessRunner.kt` und `generate/FakePdfViewer.kt` (Test).
- **Grenzen:** Für diese Dateien sieht auch das Absichern nach #576 nichts.
  Kein Wert ist kein 10.0.
- **Beleg:** Messung vom 28.11.2026 (#582): 49 von 196 Kotlin-Dateien ohne
  Wert, 14 im Hauptcode und 35 im Test.

### Gemessen wird nur im Repository

- **Befund:** keiner – das Werkzeug lehnt ab
- **Bedingungen:** Die Datei liegt außerhalb eines Git-Repositorys, etwa als
  Kopie im Scratchpad, um eine Fassung zu vergleichen. Die Antwort nennt
  dann, dass die CodeScene CLI ein Git-Repository braucht.
- **Mechanismus:** Eine Fassung zum Vergleich entsteht in der Datei selbst,
  im Arbeitsbaum, und wird danach zurückgesetzt.
- **Beleg:** am 28.11.2026 mit einer Kopie von `InvoiceRenderer.kt` im
  Scratchpad (#582).

### Datei ohne Endung

- **Befund:** keiner – das Werkzeug lehnt ab
- **Bedingungen:** Die Datei hat keine Endung, etwa die Vorlage
  `.claude/skills/rechnung/rechnungsnummer-vergabe`. Die Antwort nennt, dass
  CodeScene einen bekannten Dateityp braucht.
- **Mechanismus:** Eine Kopie mit Endung neben der Datei im Arbeitsbaum
  messen, etwa `rechnungsnummer-vergabe-messung.py`, und danach löschen.
- **Beleg:** #603, `rechnungsnummer-vergabe`: als `.py`-Kopie 9.68,
  `next_number` mit `cc = 10`.

### Vertauschte Werte bei parallelen Aufrufen

- **Befund:** keiner – ein Wert bei der falschen Datei
- **Bedingungen:** Viele `code_health_score`-Aufrufe laufen parallel, etwa
  für eine Messung über alle Dateien. Die Antwort nennt nur die Zahl, nicht
  die Datei; eine Vertauschung fällt nicht auf.
- **Mechanismus:** Für viele Dateien `code_health_review` nehmen. Seine
  Antwort trägt `path`, jeder Wert lässt sich seiner Datei zuordnen.
- **Beleg:** Messung vom 29.11.2026 mit rund 20 parallelen Aufrufen (#603):
  `Discount.kt` bekam 10 statt keinem Wert, `PlainText.kt` die 9.68 von
  `IndentedXml.kt`, `InvoiceType.kt` und `Logo.kt` keinen Wert statt 10.

## Fehlschläge

### Parameterliste statt Klasse

- **Befund:** Excess Number of Function Arguments
- **Bedingungen:** Nach „Abschnitte als Funktionen“ gehen die geteilten Werte
  einzeln als Argumente in die neuen Funktionen.
- **Was geschah:** Acht Argumente für die Folgeseiten meldete CodeScene als
  Excess Number of Function Arguments; der Umbau tauschte einen Befund gegen
  einen anderen. Das Rezept ist „Geteilte Werte als kleine Klasse“.
- **Beleg:** #580, Triage, `Pflichtangaben.kt` (Test).

## Bleibende Befunde

Befunde, deren Form ein ADR verlangt. Eine Datei mit einem solchen Befund
ist unter 9.5 kein Kandidat für ein Issue.

### `InvoiceRenderer.value`

- **Befund:** Complex Method (`cc = 9`), Large Method (`LoC = 149`)
- **Datei:** `generate/render/InvoiceRenderer.kt`, 9.18
- **Warum er bleibt:** Das `when` ohne `else` über `TemplateValue` zwingt
  jeden neuen Platzhalter zur Entscheidung. Eine eigene Funktion je Angabe
  mit Formatierschritt ist dort verworfen; eine bekommt nur, was entscheidet
  (ADR-0042).
- **Beleg:** Messung vom 28.11.2026 (#582).
