# Die PDF/A-Prüfung läuft eingebaut, der externe Prüfer bleibt wählbar

Löst ADR-0014 ab.

Ob ein Dokument ein gültiges PDF/A ist, beantworten zwei Prüfer hinter einer
Naht, `PdfAValidator` in `toolchain.validation`:

- **eingebaut** (`BuiltInPdfAValidator`): veraPDF als Bibliothek in derselben
  JVM, `org.verapdf:validation-model-jakarta`. Die Vorgabe.
- **extern** (`ExternalPdfAValidator`): das installierte Programm `verapdf` als
  eigener Prozess, hinter dem Adapter `VeraPdf` in `toolchain.process`
  (ADR-0049). Nur über `erzeuge --externe-pdfa-pruefung`.

Geprüft wird gegen ein Profil, das der Aufrufer nennt (`PdfAProfile`):
`erzeuge` setzt ein PDF/A-1b, mit `--zugferd` ein PDF/A-3u (ADR-0034); `xml`
prüft gegen das Profil, als das sich die Datei ausgibt, auch 3a und 3b
(ADR-0035). Die Bibliothek bekommt das Profil als `PDFAFlavour`, das Programm
als `-f 1b` oder `-f 3u`.

Der Generator läuft ohne installiertes veraPDF. `checkAvailable()` fragt jeder
Adapter selbst: LuaLaTeX immer, `verapdf` nur der externe Prüfer. Wer den
Schalter setzt, ohne dass das Programm da ist, bekommt einen Abbruch mit
Installationshinweis. `xml` und `design pruefen` prüfen nur eingebaut.

## Warum

**Der Grund ist die Startzeit, nicht die Prüfung.** Das Programm `verapdf`
braucht für ein einzelnes Dokument 6,4 s, davon 6,2 s für den Start seines
CLI-Wrappers; die Prüfung selbst dauert rund 50 ms. Gemessen in #226 gegen
dieselbe Fassung als Bibliothek:

| Weg | 1 PDF | 6 PDFs | 29 PDFs |
|---|---|---|---|
| Programm je Aufruf | 6,44 s | ~39 s | ~191 s |
| Bibliothek | 1,28 s | 1,65 s | 2,09 s |

Das trifft den Testlauf und den Menschen am Rechner. Ein Profil zu laden
kostet 0,7 s, deshalb bleibt jedes geladen, sobald es einmal gebraucht wurde.

**Der externe Prüfer bleibt, weil er unabhängig urteilt.** Er ist getrennt
installiert und getrennt versioniert, nicht dasselbe Stück Software, das der
Generator selbst mitbringt. Das ist eine Aussage, die eine eingebaute
Bibliothek über sich nicht machen kann, und sie ist der einzige Grund für den
zweiten Weg. Ein Ticket, das ihn als Doppelung wegräumen will, räumt genau das
weg.

**Zwei Wege laufen nicht unbemerkt auseinander.** Die Erfahrung des Projekts
ist, dass sie es tun (#52, #119). Deshalb nehmen beide dieselbe Fassung, die
Homebrew als Programm führt, und ein Test vergleicht ihr Urteil (siehe
unten). Nur der Wortlaut einer Meldung weicht ab: Das Programm setzt die Werte
des Dokuments ein, die Bibliothek liefert die Vorlage aus dem Profil. Der
Wortlaut ist Darstellung, die Regelkennung ist die Aussage.

**Ein nicht konformes PDF ist ein Ergebnis, keine Ausnahme.** Beide Prüfer
liefern ein `ValidationResult`; was daraus folgt, entscheidet das Kommando.
Kann ein Prüfer gar nicht urteilen, wirft er eine `ToolchainException`, jede
andere Ausnahme verließe `main` als Stacktrace (#294).

**Der Typesetter bekommt seinen Prüfer gereicht.** Welcher Prüfer es ist,
steht erst fest, wenn der Schalter gelesen ist. Das Kommando bekommt deshalb
eine `TypesetterFactory` statt eines fertigen Typesetters. Nebenbei wird die
Wahl prüfbar, ohne dass ein PDF entsteht: Der Test sieht, welchen Prüfer das
Kommando übergibt.

**Die `-jakarta`-Familie, weil Mustang sie nachzieht.** Mustang bringt
`validation-model-jakarta` mit, und neben `validation-model` lägen rund 800
gleichnamige Klassen im Klassenpfad. Beide Prüfer laufen mit dieser Familie
unverändert, auch ihr Vergleich.

**Am Klassenpfad des Prüfers wird nichts gekürzt.** Saxon-HE und xmlresolver
kommen über veraPDF und werden für PDF/A-1b nicht gebraucht. Ein von Hand
gekürzter Klassenpfad ist aber eine Falle, die beim nächsten Versionssprung
zuschnappt, womöglich als fehlende Regel und nicht als Absturz: Ein Urteil
fiele still anders aus. Ausgeschlossen sind dagegen zwei ganze Funktionen von
Mustang, die der Generator nie aufruft: FOP samt Batik und die Umwandlung
nach UBL (`en16931-cii2ubl`). Fehlt dort eine Klasse, gibt es einen lauten
`NoClassDefFoundError`, den die Tests des ZUGFeRD-Wegs finden; ausgeschlossen
wird an `implementation`, damit die Tests mit dem ausgelieferten Klassenpfad
laufen. Der Posten ist groß: 38 JARs mit rund 24 MB, und jedes bräuchte einen
Eintrag in `THIRD-PARTY.md`.

**veraPDF unter MPL-2.0.** veraPDF steht dual unter GPLv3+ oder MPLv2+ nach
Wahl. GPLv3 schlüge auf das Ganze durch; MPL-2.0 bindet je Datei (#226). Die
Wahl steht hier und in CLAUDE.md, weil eine Wahl, die nirgends steht, beim
nächsten Mal neu getroffen wird.

## Verworfen

- **Nur die Bibliothek, der externe Prüfer ersatzlos.** Einfacher, aber ein
  Prüfer, der mit dem Geprüften ausgeliefert wird, ist ein schwächerer Zeuge.
- **Nur das Programm, die Bibliothek nur im Test.** Dann prüften die Tests
  nicht mehr den Weg, den der Benutzer geht.
- **Die Prüfung abwählbar machen und im Stapel nachholen.** Das Urteil wanderte
  vom einzelnen Test ans Spec-Ende, das Kommando bekäme einen Schalter „gar
  nicht prüfen“, und dem Menschen am Rechner hülfe es nicht (#225).
- **Den Klassenpfad des Prüfers kürzen.** Siehe oben.
- **Die `-jakarta`-Familie wegen der Warnzeilen.** Sie vermeidet die drei
  Zeilen auf JDK 26 nicht, dort wechselt nur der Verursacher. Genommen wurde
  sie später aus einem anderen Grund, siehe oben.
- **`--externe-pdfa-pruefung` für `xml`.** Die Naht erlaubt ihn jederzeit,
  gefragt hat niemand (ADR-0035).

## Konsequenzen

- **veraPDF ist keine Voraussetzung**, weder für den Generator noch für
  seinen Build. Die Tests, die das Programm brauchen, überspringen sich, wenn
  es fehlt: übersprungen und nicht bestanden, wie beim Altersnachweis der
  EU-Liste (#79).
- **Ein Test vergleicht die beiden Prüfer** (`ToolchainIntegrationTest`): ein
  gültiges PDF/A-1b, das absichtlich nicht konforme `nicht-konform.pdf` (595
  Bytes von Hand, im Testbestand) und eine E-Rechnung als PDF/A-3u, je mit
  gleichem Urteil und gleicher Regelliste; für `kein-pdf.pdf` gilt der
  Vertrag der Naht. Er wird rot, sobald Homebrew und Maven Central
  auseinanderlaufen; das ist sein Zweck und kein Defekt.
- **Ein Versionssprung von veraPDF** hebt die Fassung im Versionskatalog
  dorthin, wo Homebrew steht.
- **Drei JVM-Warnzeilen ab JDK 24 sind unterdrückt.** veraPDF schreibt sein
  Validierungsprofil per JAXB in ein `final`-Feld.
  `-XX:+IgnoreUnrecognizedVMOptions --enable-final-field-mutation=ALL-UNNAMED`
  stellt das auf JDK 21 und 26 ab, für das ausgelieferte Programm und für die
  Tests. Unterdrückt wird damit eine **Ankündigung**: Wird die Änderung scharf
  geschaltet, läuft veraPDF gar nicht mehr, und die Option hat die Vorwarnung
  genommen. Das Programm `verapdf` schreibt dieselben drei Zeilen; der Adapter
  schneidet alles vor dem XML-Prolog weg.
- **Die Auslieferung ist groß**, rund 36 MB unter `lib/` samt Mustang
  (gemessen am 01.12.2026), für ein lokal aufgerufenes Kommando folgenlos.

## Aus ADR-0014

Inhaltlich bleibt alles, was heute gilt; der Nachtrag steht jetzt im Text.
Weggefallen sind:

- **„Die `-jakarta`-Artefakte“ und „Den Klassenpfad kürzen“ unter
  „Verworfen“**, die der Nachtrag aus ZUGFeRD neu entschieden hat: Die
  Familie kommt doch, und gekürzt wird, nur nicht am Prüfer.
- **„Ein gültiges PDF/A-1b“ als einzige Frage.** Das Profil ist eine Angabe.
- **„Maven Central führt 1.30.2“**: Die Fassung steht im Versionskatalog.
- Geschichte: der Build von 4:12 auf 1:08, die Auslieferung von 4,1 MB auf
  21 MB und `LuaLatexTypesetter` als `object`.

Entschieden in #226, ausgebaut in #294, #363 und #380.
