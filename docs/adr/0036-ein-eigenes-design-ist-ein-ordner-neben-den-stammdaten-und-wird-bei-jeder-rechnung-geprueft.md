# Ein eigenes Design ist ein Ordner neben den Stammdaten und wird bei jeder Rechnung geprüft

Löst ADR-0011 in „Verworfen: Mitgebrachte Designs“ ab. Alles andere aus
ADR-0011 gilt weiter: Ein Design ist eine Vorlage, die derselbe Renderer füllt.

Neben `helsinki` und `prag` kann eine Wurzel eigene Designs haben, je ein
Ordner unter `.rechnungsgenerator/designs/<name>/` neben den Stammdaten
(ADR-0015). Gewählt wird es wie die eingebauten mit `design: <name>`. Der
Ordner hat dieselbe Form wie ein eingebautes Design im Paket (#621):

- `design.yaml`, das Manifest, mit `vertrag`, `sprachen`, `waehrungen` und
  unter `pruefung` den Wörtern, an denen das Pflichtangaben-Netz eine Lücke
  erkennt;
- `vorlage.tex` und je Sprache eine Sprachdatei wie `de-de.tex`;
- optional `dateien/` mit Schriften und TikZ-Fragmenten, die beim Satz neben
  der Vorlage liegen. `grundlage.sty`, `sprache.tex` und `logo.*` belegt der
  Satz selbst (#625), in jeder Schreibweise. Versteckte Dateien wie eine
  `.DS_Store` bleiben draußen (#668).

Geprüft wird ein eigenes Design in drei Stufen:

1. **Beim Laden**, statisch: Vorlage und Sprachdateien wie bei den
   eingebauten, als Eingabefehler mit Datei und Zeile (#620).
2. **Bei jedem `erzeuge`**: Das gesetzte PDF wird zurückgelesen und auf die
   Pflichtangaben dieser Rechnung geprüft. Fehlt eine, kommt das PDF nicht ans
   Ziel, wie bei ungültigem PDF/A (#624).
3. **Vollständig** mit `design pruefen <name>`: elf mitgelieferte
   Beispielrechnungen, je als PDF/A-1b und als E-Rechnung (#624). Ein
   Beispiel ohne `sprache` setzt es in jeder Sprache des Designs, eines in
   einer Währung, die das Design nicht nennt, gar nicht. Dazu kommt je
   Sprache die Zeichenprobe aller Währungen des Designs (#664). Je Sprache
   setzt es zuerst ein Blatt, das erste PDF/A-1b dieser Sprache. Bricht daran
   `lualatex` ab oder hängt, endet `design pruefen` sofort mit genau diesem
   Fehler; sonst setzt es die übrigen Blätter und sammelt die Befunde, auch
   einen LaTeX-Fehler, der erst dort auftritt. Überlaufende Zeilen und
   fehlende Zeichen brechen nie ab, sie hängen oft an einem Blatt (#697).

Angelegt wird ein eigenes Design mit `design neu <name> --von <design>`, als
Kopie eines eingebauten oder eigenen; `design liste` zeigt alle (#626).

## Warum

**ADR-0011 verwarf mitgebrachte Designs, weil nur der Build prüfte**, ob ein
Design jede Pflichtangabe auf jeder Rechnungsart setzt. Eine Vorlage kann
jeden Pflicht-Platzhalter enthalten und ihn doch unsichtbar setzen. Dieser
Grund trägt nicht mehr: Das Netz liegt im Produktionscode (`MandatoryDetails`
in `pdf.sheet`, #623) und läuft bei jeder Rechnung mit eigenem Design. Für
die eingebauten bleibt es beim Netz im Build, denn jede ihrer Vorlagen ist
dort an jedem Beispiel geprüft.

**Ein Abbruch statt einer Warnung**, wenn eine Pflichtangabe fehlt. Eine
Rechnung ohne Pflichtangabe ist so falsch wie ein ungültiges PDF/A, und eine
Warnung neben einem fertigen PDF überliest man.

**Die eingebauten Designs haben dieselbe Form** (#621). So gibt es einen Weg
zu laden und zu prüfen, und die eingebauten gehen ihn jeden Tag.

**Ein strenger Vertrag statt einer Kompatibilitätsschicht** (#622). Der
Vertrag hat sich binnen zwei Monaten sechsmal bewegt (#211, #217, #353, #374,
#407, #479). Eine Schicht, die neue Makros für alte Designs füllt, müsste
jede dieser Änderungen dauerhaft mitführen. Stattdessen nennt `vertrag` die
Version, für die das Design geschrieben ist, und `DesignContract` druckt den
Vertrag als Text ab: je Schlüssel der `design.yaml`, Makro, Platzhalter,
Makro und Paket der Grundlage eine Zeile. Für Währungszeichen und Sprachdatei
steht nur die Regel für den Namen da, `\zeichen<Code>` und `<sprache>.tex`:
Welche Währungen und Sprachen es setzt, nennt das Design selbst, und eine neue
im Programm lässt jedes eigene Design gültig (#663). Der Abdruck jeder Version
liegt unter `vertrag/<n>.txt`. Ein Design mit älterer Version lehnt das
Programm ab und listet, was sich seither geändert hat; geprüft wird `vertrag`
vor allen anderen Schlüsseln.

**Vertrag 0 ist experimentell.** Jede neue Fassung darf eigene Designs
brechen, und eine Migrationsnotiz gibt es noch nicht. Solange eigene Designs
experimentell sind, wird die Version nicht gezählt: Eine Änderung schreibt
`vertrag/0.txt` neu (#670). Ein altes Design scheitert dann nicht an
`vertrag`, sondern an der Prüfung, die den alten Namen findet: einen
unbekannten Schlüssel lehnt `YamlLoader` ab, einen unbekannten Platzhalter
`TemplateCheck` mit Datei und Zeile. Ob die Version später steigt, wenn sich
etwas Wesentliches ändert, wird entschieden, wenn sich die eigenen Designs
bewährt haben. README und Release-Notes nennen das Feature experimentell.

**Eine neue Währung lehnt nur Rechnungen in ihr ab.** Ein Design nennt unter
`waehrungen`, wofür jede Sprachdatei ein Zeichen setzt; eine Rechnung in einer
anderen lehnt `WAEHRUNG_NICHT_IM_DESIGN` ab (#625). Ein altes Design bleibt so
für alle anderen Rechnungen brauchbar.

**Kein Präfix, das eingebaute geht vor.** Heißt ein eigenes Design wie ein
eingebautes, gilt das eingebaute; das eigene wird nicht geladen, und `erzeuge`
und `design pruefen` nennen den Ordner auf stderr (#667). `design neu` lehnt
den Namen eines eingebauten ab. Ein Präfix wie `eigen:` stünde in jeder
Stammdatendatei, für einen Fall, den das Anlegen schon verhindert.

**Eine Kopie statt einer Ableitung.** Ein Design, das von `helsinki` erbt,
machte die Interna von `helsinki` zur API: Jede Änderung an seiner Vorlage
bräche die abgeleiteten. Die Kopie gehört nach `design neu` ganz dem Nutzer.

**Ein Design ist Code**, wie das Logo-Fragment (ADR-0012). `lualatex` läuft
deshalb immer mit `-no-shell-escape`: Eine Vorlage kann kein Programm
aufrufen. Aus `\directlua` heraus sperrt das auch Schreiben, Löschen und
Umbenennen außerhalb des Arbeitsordners (`io.open`, `os.remove`,
`os.rename`), und `os.execute` liefert nil. `\directlua` selbst läuft weiter,
wie ADR-0046 es für das Logo hinnimmt. `--safer` geht nicht: luaotfload
bricht damit schon beim Laden ab, und jedes Design lädt es über `fontspec` in
`grundlage.sty`. Es entstünde kein PDF, mit vorhandenem wie mit leerem
Schrift-Cache. Gemessen am 01. und 02.12.2026 mit TeX Live 2026 (LuaHBTeX
1.24.0) und luaotfload 3.29 (#678).

## Verworfen

- **Nur warnen, wenn eine Pflichtangabe fehlt.** Siehe oben.
- **Eine Kompatibilitätsschicht** für alte Designs. Siehe oben.
- **Ableitung eines eingebauten Designs.** Siehe oben.
- **Ein Kotlin-Plugin je Design.** Ein Design bleibt eine Vorlage mit dem
  Vokabular aus ADR-0017; keine eigenen Platzhalter, keine Bedingung über
  `\ifblank` hinaus. Ein Plugin entschiede je Design neu, was ADR-0011 einmal
  in Kotlin entscheiden lässt.
- **Eigene Designs auch benutzerweit**, etwa unter `~/.config`. Zuerst nur die
  Ablage: Dort liegen Stammdaten und Logo schon, und eine Wurzel bleibt
  vollständig, wenn man sie kopiert.
- **Ein Präfix für eigene Designs.** Siehe oben.
- **`lualatex` mit `--safer`.** Siehe oben: luaotfload bricht damit ab.
- **`design pruefen` nur als PDF/A-1b.** Ein PDF/A-3u kann anders brechen, etwa
  an Metadaten, die nur mit eingebettetem XML entstehen.
- **Jedes Beispiel in jeder Währung.** Eine Fremdwährung mit Umsatzsteuer
  braucht einen Kurs (ADR-0027), Abschlags- und Schlussrechnung gehen in ihr
  gar nicht (ADR-0038). Die Zeichenprobe stellt jede Währung auf ein Blatt
  (#664).
- **Abbruch beim ersten LaTeX-Fehler**, auf welchem Blatt auch immer. Ein
  Fehler, der nur ein Blatt trifft, etwa nur mit Rabattspalte, verdeckte die
  Befunde aller Blätter dahinter bis zum nächsten Lauf (#697).
- **Nur ein Blatt vorweg.** Ein Fehler in einer Sprachdatei kostete weiter
  alle Blätter dieser Sprache, bei drei Sprachen rund 20 (#697).

## Konsequenzen

- **Jede Änderung am Vertrag macht `DesignContractTest` rot.** Solange der
  Vertrag experimentell ist, schreibt sie `vertrag/0.txt` neu, und `vertrag`
  in den `design.yaml` bleibt 0 (#670). Steigt die Version später, kommt der
  neue Abdruck unter `vertrag/<CURRENT>.txt`, `vertrag` in jeder
  `design.yaml` zieht nach, und frühere Abdrücke bleiben.
- **`erzeuge` mit eigenem Design liest das PDF zurück.** Das kostet eine
  Textextraktion je Rechnung; die eingebauten sparen sie sich.
- **Die Beispielrechnungen liegen zweimal**, unter `src/test/resources/` und
  im Paket unter `beispiele/`. Ein Test hält beide zeichengleich.
- **`design pruefen` wächst mit den Sprachen.** Für ein Design mit drei
  Sprachen und allen Währungen sind es 58 Sätze und drei Zeichenproben (#664).
- **Die Seitenzahl je Beispiel steht weiter im Test** (`PflichtangabenRun`),
  nicht im Manifest; ein eigenes Design darf anders umbrechen.
- **Das Paket `pdf` ist die Strecke zum geprüften PDF**, die `erzeuge` und
  `design pruefen` teilen (ADR-0029, Nachtrag vom 01.12.2026).

Durchdacht in der Notiz aus #617, umgesetzt in #618, #629 bis #632, #636 bis
#640 (Issues #619 bis #626).

## Nachtrag vom 03.12.2026: ein Design als ZIP

Ein eigenes Design kann auch als `designs/<name>.zip` neben den Stammdaten
liegen, gewählt wie ein Ordner mit `design: <name>` (#698). Ausgepackt ist es
dasselbe Design: Seine Dateien liegen in der Wurzel des ZIP oder in genau
einem Ordner `<name>/`, so wie „Komprimieren“ im Finder packt; `__MACOSX/` und
versteckte Einträge bleiben draußen. Gelesen wird es bei jedem `erzeuge`
direkt als ZIP-Dateisystem des JDK und geht denselben Weg beim Laden, Prüfen
und Setzen. Eine Meldung nennt eine Datei darin als
`…/designs/havana.zip: vorlage.tex`. `design neu --von` macht aus einem ZIP
einen Ordner; ein ZIP als Ziel gibt es nicht.

**Direkt gelesen statt eingespielt.** Ein Design soll sich als eine Datei
weitergeben lassen und so benutzbar sein. Ausgepackt gäbe es zwei Stände, die
auseinanderlaufen, und das ZIP wäre nicht mehr die Quelle.

**Ordner und ZIP gleichen Namens sind ein Eingabefehler**, der beide nennt.
Gegen ein eingebautes Design gleichen Namens verhindert `design neu` den
Konflikt, und das eingebaute geht vor (#667). Zwischen Ordner und ZIP
verhindert ihn nichts, und eine Rechnung im falschen Design fiele niemandem
auf. Ein ZIP mit dem Namen eines eingebauten Designs wird wie ein Ordner nicht
geladen, und eine Warnung auf stderr nennt es.

**Ein ZIP kommt von jemand anderem.** Abgelehnt werden, als Eingabefehler:

- ein Eintrag mit `..`, absolutem Pfad oder Laufwerksbuchstaben, auch mit `\`
  als Trenner;
- ein symbolischer Link. Das ZIP-Dateisystem des JDK zeigt ihn als Datei mit
  dem Zielpfad als Inhalt und folgt ihm nie (gemessen mit JDK 26); statt einer
  verlinkten Schrift stünde eine Textdatei im Design, und `lualatex` scheiterte
  mit einer Meldung, die niemand versteht. Erkannt wird er am Dateityp
  `S_IFLNK` in den externen Attributen des Zentralverzeichnisses, gelesen von
  `ZipDirectory` ohne neue Abhängigkeit;
- ein verschlüsselter Eintrag;
- mehr als 50 MB ausgepackt, gezählt an den gelesenen Bytes: Die Größe im
  Zentralverzeichnis kann lügen.

Das ZIP-Dateisystem bleibt offen, solange das Programm läuft; jeder Satz liest
aus ihm. Am Vertrag ändert das ZIP nichts, eigene Designs bleiben
experimentell.

Verworfen:

- **Einspielen**: `design einspielen havana.zip` packte nach
  `designs/havana/` aus. Siehe oben.
- **Ein Pfad zum ZIP in den Stammdaten.** Wer vom ZIP zum Ordner wechselt,
  müsste dann die Stammdaten ändern; so bleibt es bei `design: <name>`.
- **Ordner vor ZIP, mit Warnung.** Siehe oben: Eine Warnung neben einem
  fertigen PDF überliest man.

Entschieden in der Triage von #698 am 02.12.2026, umgesetzt in #698.
