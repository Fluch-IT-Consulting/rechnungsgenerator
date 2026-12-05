# Rechnungsgenerator

Kotlin/Gradle-Projekt: erzeugt aus einer Rechnungsdatei und den Stammdaten
(beide YAML) eine deutsche Rechnung als PDF/A-1b, mit `--zugferd` als
E-Rechnung (PDF/A-3u mit XML). Satz über LuaLaTeX, PDF/A-Prüfung über
veraPDF. Kommandos: `erzeuge`, `design`, `abschlaege`, `einrichten`, `xml`, `skill`.

Diese Datei sagt, wie man hier arbeitet. Warum etwas so ist, steht im ADR,
im Issue oder am Code – nicht hier.

## Befehle

- `./gradlew build` – kompiliert, testet, lintet; das volle Netz samt
  LuaLaTeX und PDF/A-Prüfung
- `./gradlew build -PohneToolchain` – ohne die Tests mit Tag `Toolchain`, so
  läuft die CI; reicht für Änderungen abseits von Satz und E-Rechnung
- `./gradlew test`, `./gradlew ktlintCheck` / `ktlintFormat`
- `./gradlew installDist` – Kommando nach `build/install/rechnungsgenerator/bin/`
- `EU_LISTE_ALTERSPRUEFUNG=aus ./gradlew build` – einen älteren Stand bauen,
  etwa bei `git bisect`; der Altersnachweis der EU-Liste gilt dann als
  übersprungen. Stände vor #79 kennen den Schalter nicht.
- `scripts/deutsche-bezeichner.py` – misst deutsche Bezeichner, endet mit 1,
  solange es etwas findet

## Wo was steht

- `CONTEXT.md` – das Glossar. Es zieht die Grenze der Begriffe.
- `docs/adr/` – die Entscheidungen, der Dateiname sagt welche. Vor einer
  Änderung das ADR des Bereichs lesen, samt „Verworfen“ und Nachträgen.
  Entscheidungen ohne ADR stehen im Issue, auf das Code oder Test verweisen.
  Ein abgelöstes ADR zieht nach `docs/adr/abgeloest/` (#651); seine Nummer
  bleibt vergeben, die nächste zählt beide Ordner.
- `docs/notizen/` – durchdachte, aber **nicht entschiedene** Fragen, je eine
  Datei mit Datum. Wer eine davon neu aufwirft, liest erst nach; binden tun
  sie nicht. Eine Notiz steht auf heutigem Stand, ohne Nachträge. Ist ihre
  Frage entschieden, fällt sie weg, und das ADR nennt das Issue oder den Pull
  Request, in dem sie steht (#470).
- `src/main/resources/designs/` – je Design ein Ordner (`helsinki/`, `prag/`)
  mit `design.yaml`, `vorlage.tex` und je Sprache einer Sprachdatei
  (`en-gb.tex`); daneben `templates/grundlage.sty`, die gemeinsame Grundlage.
- `src/test/resources/` – Beispielrechnungen und Vergleichsdateien
  (`*-erwartet.tex`, `*-inhalt.tex`, `*-erwartet.xml`). Welches Beispiel zu
  welcher Rechnungsart gehört, steht in `exampleInvoices`
  (`core/model/TestFixtures.kt`).
- Das Pflichtangaben-Netz, `MandatoryDetails` in `pdf/sheet`, prüft am
  zurückgelesenen PDF. Im Build setzt es die Beispiele zu echten PDFs: vier
  Klassen über `PflichtangabenRun` in `pdf/typesetting` (Test).
- `.claude/skills/rechnung/` – der Skill zum Anlegen einer Rechnung, samt
  `naechste-nummer.py`, `offene-abschlaege.py` und der Vorlage des
  Vergabeskripts, `rechnungsnummer-vergabe` (ADR-0031). Sein Text gilt auch
  außerhalb des Repositorys (#550) und ruft deshalb `rechnungsgenerator` aus
  dem PATH. **In diesem Repository** ist damit
  `build/install/rechnungsgenerator/bin/rechnungsgenerator` gemeint. Fehlt es,
  oder kennt es ein Unterkommando oder einen Schlüssel aus dem Skill nicht,
  ist es älter als der Skill: vorher `./gradlew installDist`.
  Ein benutzerweit eingehängter Skill (`rechnungsgenerator skill
  installieren`, ADR-0030) verdrängt den gleichnamigen hier. Wer am Skill
  arbeitet, ruft vorher `rechnungsgenerator skill entfernen` und danach wieder
  `installieren`. Das ist eine Gewohnheit und kein Netz.
- `.claude/skills/code-health/` – der Ablauf eines Umbaus nach Code Health
  und `rezepte.md`, das Rezeptbuch dieser Codebasis (ADR-0032). Nur im
  Repository, nicht im Paket.
- Das **Wiki** (deutsch, eigenes Repository `rechnungsgenerator.wiki.git`)
  erklärt die Anwendung; jede Seite nennt in einer Zeile `Code:`, was sie
  beschreibt. Ändert ein PR etwas, das eine Seite beschreibt, nennt er Seite
  und Änderung unter `Wiki:`; nach dem Merge wird sie nachgezogen, gepusht erst
  nach Martins Freigabe. Beispiele zeigen einen Ausschnitt aus
  `src/test/resources/` samt Link; ein Bild ist die erste Seite, gesetzt mit
  den Test-Stammdaten, `pdftoppm -r 90 -png -singlefile -f 1 -l 1`, mit 2 px
  Rahmen in `#C0C0C0`.

### Pakete

```
Main.kt           Einstieg; übersetzt die Fachfehler aller Kommandos
generate/         erzeuge
design/           design neu, liste, pruefen
pdf/              die Strecke von der AcceptedInvoice zum geprüften PDF;
                  ihr Eingang InvoicePdf
  render/         LaTeX aus der AcceptedInvoice
  einvoice/       XML der E-Rechnung (CiiWriter)
  sheet/          das gesetzte PDF zurückgelesen; das Pflichtangaben-Netz
  typesetting/    Satz und Einbetten hinter der Naht Typesetter
prepayments/      abschlaege
setup/            einrichten – kennt aus dem Kern nur model
xml/              xml – kennt den Kern gar nicht
skill/            skill – importiert nichts aus dem Projekt
toolchain/        gemeinsamer Rand: ToolchainException, XmlParser;
                  importiert nichts aus dem Projekt
  process/        Adapter auf ein Programm hinter ProcessRunner
  signing/        Schlüssel und Signierer des PDF
  validation/     Prüfer für PDF/A und das XML der E-Rechnung
core/             accepted → rules → calculation → model → localization → values
                  Blätter ohne Projektimporte: text, serialization
```

Ein Kommando importiert aus seinem Paket, der Strecke `pdf`, dem Rand und dem
Kern, nie aus einem anderen Kommando. Rand und Strecke sind nach Art
geschnitten, nicht nach Verbraucher (ADR-0049); in `pdf` kommt nur, was auf
dem Weg zum geprüften PDF liegt. Der Schnitt trennt den Rand, nicht
die Mitte: Was beide Kommandos brauchen, ist der größere Teil, deshalb bleibt
der Kern beisammen. Maßgeblich ist die Tabelle in `PackageStructureTest`; die
Gründe stehen in #107, #304, #310, #312, #431, #432 und ADR-0049.

## Arbeitsregeln

### Rechnen und prüfen

- Geld nur als `BigDecimal`: Einzelpreise als `Price`, Beträge als `Money`,
  der einzige Übergang ist `Price.roundToAmount()`. Summen, Steuer und
  Fälligkeit rechnet Kotlin; die Vorlage setzt nur (ADR-0042, ADR-0043).
- Eine neue Prüfung ist ein Befund mit Kennung in `Rule`, in einer
  Regelgruppe unter `core/rules` neben ihrem gleichnamigen Test, geprüft am
  fertig gerechneten Ergebnis (ADR-0004). Kennungen sind deutsch und nicht
  nummeriert; Tests fragen die Kennung, nicht den Wortlaut.
- Wo ein Kommentar, ein Testname oder ein Dokument eine Regel nennt, nennt es
  ihre Kennung, etwa `ABSCHLAG_OHNE_VEREINNAHMUNG`.
- Ein `when` über `InvoiceKind`, `InvoiceType` oder `Language` hat kein
  `else`. Eine neue Rechnungsart entscheidet in jeder Regelgruppe, im
  Renderer, im `InvoiceVariableResolver` und im `CiiWriter`; nur
  `prepaymentOf` hat ein `else` (ADR-0008, ADR-0034). Ihr YAML-Wert heißt wie
  im Glossar, ihr Eintrag in `InvoiceType` nennt jede Antwort ausdrücklich
  (ADR-0009).
- Eingaben liest `YamlLoader`, und er übersetzt die Lesefehler samt
  Dateiname und Fundstelle, auch die von kaml (#52, #515).

### Satz

- Der Renderer liefert Werte und Makroaufrufe, das Satzbild steht in der
  Vorlage. Wer für ein Design ein Wort braucht, das `TemplateValue` und
  `TemplateMacro` nicht haben, liest zuerst ADR-0042.
- In `grundlage.sty` gehört nur, was in einem anderen Design *falsch* wäre,
  nicht was nur *anders* wäre (ADR-0022).
- Ziffern kommen als `\betrag{8337.50}` mit `toPlainString()`, die
  Schreibweise wählt die Sprachdatei (ADR-0043).
- Ein Logo ist ein TikZ-Fragment; eine Bilddatei per `\includegraphics`
  bricht PDF/A-1 (ADR-0046).
- Was die Bytes des PDF bestimmt, gehört in `PdfSources`. Der Jobname bleibt
  `fileBaseName`: pdfx bildet aus ihm die DocumentID (ADR-0045).
- **Neues Design** (ADR-0050): ein Ordner unter `designs/` (#621) mit einer
  Vorlage, die Grundlage und
  `\input{sprache}` lädt und die Folgeseiten selbst setzt (ADR-0039); je
  Sprache eine Sprachdatei mit allen `\wort…`, jedem `\zeichen…` und
  `\eurobetrag` (ADR-0037, ADR-0038, ADR-0027); einer `design.yaml` mit `vertrag`,
  `sprachen`, `waehrungen` und den Wörtern, an denen das Pflichtangaben-Netz Lücken erkennt; ein
  Eintrag in `Design.BUILT_IN`; je Sprache ein Volltext als Vergleichsdatei;
  ein Eintrag mit den Seitenzahlen in `PflichtangabenRun.designs`.
- **Neue Sprache** (ADR-0037): ein Wortlaut in jedem `when`. Kommt sie
  schrittweise, bringt sie die Regel mit, die ablehnt, was sie noch nicht
  kann. In englischen Sätzen steht ein Datum am Satzende oder vor einem Komma.
  Deutsch bleibt, was sich an den Rechnungssteller richtet: Befunde,
  Meldungen, YAML-Schlüssel und -Werte, Jobname, BT-33.
- **Neue Währung** (ADR-0038): ein Eintrag in `Currency`; ein Design, das sie
  setzt, nennt sie unter `waehrungen` und hat ein `\zeichen…` in jeder
  Sprachdatei (#625).
- **Vertrag der Designs** (#622): Ändert sich, was ein Design voraussetzt
  (Makro, Platzhalter, Grundlage), wird `DesignContractTest`
  rot. Solange eigene Designs experimentell sind, bleibt
  `DesignContractVersions.CURRENT` bei 0: den neuen Abdruck als
  `src/main/resources/vertrag/0.txt` ablegen, `vertrag` in den `design.yaml`
  bleibt (#670, ADR-0036).

### E-Rechnung und Werkzeuge

- Das XML schreibt `CiiWriter`, jede Zahl aus der `CalculatedInvoice`. Kann
  er eine Angabe nicht schreiben, bricht `erzeuge --zugferd` mit einer
  Kennung für genau sie ab, statt sie wegzulassen (ADR-0034).
- XML liest das Programm nur über `XmlParser`.
- Bei einem Versionssprung von Mustang zuerst `EInvoiceEmbedderTest` lesen.
  Bringt er eine neue ZUGFeRD-Fassung mit, braucht `CiiWriterTest` den neuen
  Pfad zum Schematron (`/xslt/ZF_…`).
- Externe Programme laufen über `ProcessRunner`.
- veraPDF ist unter **MPL-2.0** eingebunden, nicht unter GPLv3+ (ADR-0047).

### Kommandos

- Ein Unterkommando je Art von Ergebnis, kein Schalter, der die Ausgabe
  wechselt (ADR-0003).
- stdout trägt nur das Ergebnis; was mit einem Code ungleich 0 endet, steht
  auf stderr. Fachfehler (`InputFileException`, `ToolchainException`,
  `RejectedException`) wirft das Kommando durch, übersetzt werden sie in
  `execute()` (#119).
- Kommt ein zweiter Weg zu einer Rechnungsdatei, ziehen Zieldatei,
  Überschreibschutz und PDF/A-Urteil aus `GenerateCommand.run` heraus, statt
  abgeschrieben zu werden (#359).

### Tests

- Ohne gültiges PDF/A kein grüner Build. Ein Test, dem ein optionales
  Programm fehlt, gilt als übersprungen, nie als bestanden.
- Wird eine Vergleichsdatei rot, ist das **eine Frage und keine Aufgabe**:
  erst klären, ob die Änderung gewollt ist, dann die Datei neu erzeugen und
  das PDF gegen das vorherige prüfen. Gleiche Prüfsumme heißt: nichts
  geändert; weicht sie ab, entscheidet das Bild (`pdftoppm`), denn schon eine
  Leerzeile der Vorlage ändert die Trailer-ID. Einen Schalter zum
  Neu-Erzeugen gibt es nicht.
- Eine neue schwere Testklasse in `pdf.typesetting` kann die Verteilung
  auf die Forks verschieben; die Messung steht an `maxParallelForks` in
  `build.gradle.kts`.
- Die YAML-Beispiele und Skripte des `rechnung`-Skills stehen unter Test;
  nach einer Änderung am Skill bauen.

### Paketstruktur

- Ein neues Paket kommt in die Tabelle von `PackageStructureTest`.
- Importe aus dem eigenen Paket lässt ktlint stehen; nach einem Umzug von
  Hand löschen.
- Die Testpakete spiegeln die Hauptpakete. Geteilte Helfer liegen im
  Testpaket dessen, was sie bauen oder prüfen (`core/model/TestFixtures.kt`,
  `core/rules/CheckHelpers.kt`, `core/accepted/AcceptedHelpers.kt`).

## Konventionen

- Bezeichner Englisch, Kommentare Deutsch. Ein Kommentar **warnt**
  (ADR-0028): Er steht nur, wo man die Stelle ohne ihn falsch ändern würde,
  in ein bis zwei Zeilen. BT-Nummern, Paragraphen und Verweise auf ADR, Issue
  oder Regel sind immer erlaubt; Verworfenes steht im ADR, Geschichte im
  Issue.
- **Fachbegriffe aus `CONTEXT.md` ohne eingebürgerte englische Entsprechung**
  heißen auch im Code so, bis in lokale Variablen: `abschlag`, `anteil`,
  `restbetrag`, `vereinnahmt`, `zeitraum`. Eine Übersetzung wie
  `downPayment` wäre ein zweites Vokabular neben dem Glossar. Hat der Begriff
  eine eingebürgerte Entsprechung, gilt sie: `invoiceNumber` wie BT-1. Alles
  ohne Fachbezug bleibt englisch: `expected`, `rows`, `message`.
- **Keine echten Firmen- oder Kundendaten** – nicht im Code, nicht in
  Testdaten, Dokumentation und Skills, und erst recht nicht in GitHub-Issues:
  Die werden mit dem Repo öffentlich, und ihre Versionshistorie und die
  Benachrichtigungsmail behalten jeden Text. Beispiele mit fiktiver Firma,
  „Kunde A“, Test-IBAN (DE89 3704 0044 …) und erfundener USt-IdNr. Die echten
  Stammdaten liegen außerhalb des Repos unter `RECHNUNGEN_DIR` aus
  `.claude/settings.local.json`.
- ktlint muss vor jedem Commit grün sein. Ein Hook in `.claude/settings.json`
  ruft nach jeder Änderung an einer `.kt`/`.kts`-Datei `ktlintFormat` auf.
- Ein Kommentar im Versionskatalog, der ein Issue nennt, ist eine
  **Bedingung**: Bevor ein Dependabot-PR diese Zeile anhebt, das Issue lesen;
  trägt seine Begründung noch, geht der Bump durch, sonst nicht. Das ist eine
  Gewohnheit und kein Netz; warum kein `ignore` in `dependabot.yml`, steht in
  #253.

## Umgebung

- macOS, TeX Live lokal (`lualatex` in `/Library/TeX/texbin`), JDK 26 lokal;
  der Build zielt per Toolchain auf JDK 21.
- `pdftotext` und `pdftoppm` aus poppler (Homebrew `poppler`); `pdftotext`
  braucht auch der Build.
- veraPDF (Homebrew `verapdf`) ist optional: nur für
  `--externe-pdfa-pruefung`; ohne es überspringen sich zwei Tests.
- Der CodeHealth-MCP von CodeScene (`codescene`) ist optional. Ist er
  verbunden, prüft `code_health_review` jede geänderte Quelldatei und vor dem
  Commit `pre_commit_code_health_safeguard` die vorgemerkten. Ein gesunkener
  Wert ist eine Frage und keine Aufgabe: Verlangt ein ADR die Form, etwa das
  `when` ohne `else`, bleibt sie und der Bericht nennt den Befund; sonst
  behebt ihn die Änderung. Vor jedem Umbau, der einen Befund behebt, lädt der
  Agent den Skill `code-health`. Ziel sind 9.5 je Datei unter `src/main` und
  je Skript, das `build.gradle.kts` in den Skill des Pakets legt. Das ist eine
  Gewohnheit und kein Netz.
- CodeScene analysiert jeden Pull Request über seine GitHub-App und meldet
  das Ergebnis als Check; die Quality Gates stehen in
  `.codescene/custom-quality-gates.json` (ADR-0033). Ein roter Check ist wie
  beim MCP eine Frage und keine Aufgabe: Der Pull Request nennt den Befund und
  das ADR, das die Form verlangt, oder behebt ihn. Pflicht für den Merge ist
  der Check nicht.
- `python3` mit PyYAML für die Skripte des `rechnung`-Skills – auch der Build
  ruft sie auf. Sie laufen ab Python 3.9, dem `/usr/bin/python3` von macOS;
  die CI testet sie unter genau dieser Fassung (#553). Fehlt PyYAML, nennt das
  Skript den Befehl, der beim laufenden Interpreter geht.

## Agent skills

### Issue tracker

Issues und Specs liegen als GitHub-Issues in
`Fluch-IT-Consulting/rechnungsgenerator`, bedient über die `gh`-CLI.
Siehe `docs/agents/issue-tracker.md`.

### Triage labels

Die fünf Standardrollen, Label gleich Rollenname.
Siehe `docs/agents/triage-labels.md`.

### Domain docs

Single-Context: ein `CONTEXT.md` und `docs/adr/` in der Wurzel.
Siehe `docs/agents/domain.md`.
