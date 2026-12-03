# Rechnungsgenerator

Ein Kommandozeilenprogramm, das aus maschinenlesbaren Daten eine deutsche
Rechnung macht: als PDF/A-1b, auf Wunsch als E-Rechnung nach ZUGFeRD – ein
PDF/A-3u, das die Rechnung zusätzlich als XML trägt. Die Rechnung steht in einer
YAML-Datei, der Rechnungssteller in seinen Stammdaten; alles Weitere rechnet,
prüft und setzt das Programm. Aus einer E-Rechnung, auch einer fremden, liest es
das XML wieder aus, sobald sie ihre Prüfung besteht.

Abgerechnet wird als Rechnung, Teilrechnung, Abschlags- und Schlussrechnung oder
Storno, in sieben Steuerkategorien samt Reverse Charge, mit Rabatt und Skonto,
auf Deutsch oder Englisch und in neun Währungen. Zwei Designs stehen zur Wahl,
mit eigenem Logo. Ein eigenes Design entsteht als Kopie eines der beiden; das
ist noch experimentell, und ein Update kann es brechen.

Geschrieben in Kotlin, gebaut mit Gradle. Die ausführliche Anleitung steht im
**[Wiki](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki)**.

## Die Idee

Die Rechnungsdatei darf gern eine KI schreiben, etwa Claude Code mit dem
mitgelieferten Skill `rechnung`. Ab der Datei ist keine KI mehr im Spiel, und
alles läuft deterministisch: Summen, Umsatzsteuer, Skonto und Fälligkeit rechnet
das Programm in Dezimalzahlen, nicht in Gleitkomma. Vor dem Satz prüft es die
Rechnung gegen seine Regeln und meldet jeden Widerspruch auf einmal; dann
entsteht keine Rechnung. Das fertige PDF prüft es auf PDF/A, das XML einer
E-Rechnung gegen Schema und Schematron. Ein wiederholter Lauf ergibt dasselbe
PDF, Byte für Byte.

Was eine KI falsch machen kann, steht damit in der YAML-Datei, lesbar in zwanzig
Zeilen, und nirgends sonst. Ob 86,5 Stunden stimmen, weiß nur, wer sie geleistet
hat; dass Betrag, Steuer und Pflichtangaben daraus richtig auf der Rechnung
stehen, ist Sache des Programms.

Es fügt sich in einen bestehenden Ablauf: Rechnungen sind Textdateien in einem
gewöhnlichen Verzeichnis, gut in Git aufgehoben. stdout trägt nur das Ergebnis,
Meldungen stehen auf stderr, der Exitcode sagt, ob es geklappt hat – das genügt
für ein Skript, ein Makefile oder einen Agenten. Die nächste Rechnungsnummer
nennt ein Skript in der Ablage, nicht die KI. Es kennt die eigenen Nummernkreise
und vergibt keine schon belegte Nummer, und ein Muster in den Stammdaten weist
jede Nummer ab, die nicht passt. Das Design wählen die Stammdaten, eine einzelne
Rechnung kann abweichen.

## Für wen

Für Selbstständige, die ihre Rechnungen selbst schreiben und sich im Terminal zu
Hause fühlen; wer Homebrew und YAML kennt, kommt am schnellsten an.

Eine Buchhaltung ist es nicht: Das Programm schreibt Rechnungen, mehr nicht.
Zahlungseingänge, Mahnungen, Buchungen und die Umsatzsteuer-Voranmeldung bleiben
Sache der Buchhaltung, die das PDF oder die E-Rechnung bekommt.

Installiert und erprobt ist das Programm auf dem Mac. Die Arbeit mit einer KI
ist für Claude Code gebaut und nur mit ihm erprobt.

## Installation

Über Homebrew, aus dem Tap
[Fluch-IT-Consulting/homebrew-tap](https://github.com/Fluch-IT-Consulting/homebrew-tap):

```bash
brew tap fluch-it-consulting/tap
brew install fluch-it-consulting/tap/rechnungsgenerator
```

Eine neue Fassung kommt mit `brew upgrade`.

Daneben braucht das Programm im PATH:

- ein JDK 21 oder neuer, etwa `brew install openjdk`. Fertig führt Homebrew
  das nur für Apple Silicon ab macOS 15; auf Intel-Macs und auf macOS 14 baut
  es openjdk aus dem Quelltext, und dort ist ein fertiges JDK, etwa von
  [Temurin](https://adoptium.net/), der schnellere Weg.
- TeX Live mit `lualatex`, etwa `brew install --cask mactex-no-gui`. Das
  Programm prüft das beim Start und sagt es, wenn es fehlt.
- nur für `--externe-pdfa-pruefung`: [veraPDF](https://verapdf.org/) –
  `brew install verapdf`. Ohne den Schalter prüft eine eingebaute Fassung
  derselben Bibliothek (ADR-0047).

## Die erste Rechnung

Die Stammdaten des Rechnungsstellers – Firma, Anschrift, USt-IdNr.,
Bankverbindung – liegen in einer **Wurzel**, einem Verzeichnis mit dem Ordner
`.rechnungsgenerator/`. Angelegt wird sie mit einer Vorlage zum Ausfüllen:

```
cd ~/Rechnungen
rechnungsgenerator einrichten
```

Dann je Rechnung eine YAML-Datei irgendwo unterhalb der Wurzel, etwa
`~/Rechnungen/2026/R26-042.yaml`:

```yaml
nummer: R26-042
datum: 2026-08-14
leistungszeitraum:
  von: 2026-07-01
  bis: 2026-07-31
kunde:
  name: Beispiel Software GmbH
  anschrift:
    strasse: Industriestraße 1
    plz: "90402"
    ort: Nürnberg
positionen:
  - bezeichnung: IT-Beratungsleistungen
    menge: 86.5
    einheit: Std.
    einzelpreis: 95.00
```

```
rechnungsgenerator erzeuge ~/Rechnungen/2026/R26-042.yaml
```

```
/Users/erika/Rechnungen/2026/R26-042.pdf
PDF/A-1b: gültig
```

Das PDF entsteht neben der Rechnungsdatei. Summen, Umsatzsteuer und
Fälligkeit rechnet das Programm; Widersprüche in der Datei melden sich alle auf
einmal, und dann entsteht keine Rechnung. Alle Beispiele hier und im Wiki sind
erfunden.

## Kommandos

| Kommando | Was es tut | Im Wiki |
|---|---|---|
| `einrichten` | legt die Wurzel mit einer Vorlage der Stammdaten an | [Einrichten](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Einrichten) |
| `erzeuge` | setzt eine Rechnungsdatei als PDF/A-1b, mit `--zugferd` als E-Rechnung | [Die Rechnungsdatei](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Die-Rechnungsdatei), [E-Rechnung](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/E-Rechnung) |
| `abschlaege` | schreibt aus Abschlagsrechnungen den Block für die Schlussrechnung | [Rechnungsarten](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Rechnungsarten#schlussrechnung) |
| `design` | legt ein eigenes Design an (`neu`), zeigt die Designs (`liste`) und prüft eines an Beispielrechnungen (`pruefen`); eigene Designs sind experimentell | [Eigene Designs](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Eigene-Designs) |
| `xml` | prüft eine E-Rechnung und gibt ihr XML aus | [E-Rechnung](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/E-Rechnung#das-xml-auslesen) |
| `skill` | hängt den Skill `rechnung` bei Claude Code ein und nimmt ihn wieder weg | [Mit Claude Code](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Mit-Claude-Code) |

stdout trägt nur das Ergebnis, Meldungen stehen auf stderr; der Exitcode ist 0
nur bei Erfolg. `rechnungsgenerator <kommando> --help` nennt die Optionen,
`rechnungsgenerator --version` die Fassung.

Weiter im Wiki: [Steuern](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Steuern),
[Sprachen und Währungen](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Sprachen-und-W%C3%A4hrungen),
[Designs](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Designs),
[Meldungen](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Meldungen)
und [Mit Claude Code](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Mit-Claude-Code),
der Skill `rechnung`, der Rechnungen im Gespräch anlegt.

## Mit Claude Code

Das Paket bringt den Skill `rechnung` mit: Er legt eine Rechnung im Gespräch
an, von der nächsten freien Nummer bis zum geprüften PDF. Eingehängt wird er
einmal:

```bash
rechnungsgenerator skill installieren
```

Das legt `~/.claude/skills/rechnung` als Link auf den Skill im Paket an – unter
`CLAUDE_CONFIG_DIR`, wenn die Variable gesetzt ist. Danach kennt Claude Code
den Skill in jeder Sitzung, und eine neue Fassung kommt mit `brew upgrade` von
selbst. `rechnungsgenerator skill status` zeigt, wohin der Link zeigt.

Vor `brew uninstall` nimmt `rechnungsgenerator skill entfernen` den Link wieder
weg; danach gibt es das Kommando nicht mehr. Ist das vergessen, genügt
`rm ~/.claude/skills/rechnung`.

Der Skill braucht `python3` ab 3.9 mit PyYAML. Fehlt PyYAML, nennt er den
Befehl, der bei dem Python geht, das gerade läuft. Die Ablage findet er, wenn
Claude Code in ihr gestartet wird, also in der Wurzel oder darunter, oder über
die Umgebungsvariable `RECHNUNGEN_DIR`.

Die nächste Rechnungsnummer nennt ein Vergabeskript in der Ablage,
`.rechnungsgenerator/rechnungsnummer-vergabe`. Der Skill legt es beim ersten
Mal an: Er fragt, wie die eigenen Nummern aussehen, und trägt das in eine
Vorlage ein, etwa `R%y-(\d{3})` und `R%y-{:03d}` für `R26-012`. Wer schon
Rechnungen geschrieben hat, bestätigt einmal je Nummernkreis die erste
Nummer. Mehr im Wiki unter
[Mit Claude Code](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Mit-Claude-Code).

## Stand

Die Fassung steht noch auf 0.x: Die Schlüssel der YAML-Dateien sind die
Schnittstelle des Programms, und sie sind nicht fertig. Offen ist ein Nachlass
auf die ganze Rechnung. Die Rechnungskorrektur – das Berichtigen einzelner
Positionen, statt ganz zu stornieren – ist erwogen und mangels Anlass
zurückgestellt (#64).

## Entwicklung

```
./gradlew build                   # kompiliert, testet, lintet
./gradlew build -PohneToolchain   # ohne die Tests mit LuaLaTeX; so baut die CI
./gradlew test                    # nur Tests
./gradlew ktlintFormat            # Formatierung korrigieren
./gradlew installDist             # Programm nach build/install/rechnungsgenerator/bin/
```

Zum Bauen genügt ein JDK 17+; Gradle lädt das Build-JDK bei Bedarf selbst. Der
volle Build setzt echte PDFs und braucht neben TeX Live `pdftotext` aus poppler
(`brew install poppler`). Python ab 3.9 mit PyYAML braucht jeder Build, auch
der mit `-PohneToolchain`: Tests rufen die Skripte des `rechnung`-Skills auf.
Fehlt PyYAML, nennt das Skript den Befehl, der bei dem Python geht, das gerade
läuft. Ohne gültiges PDF/A ist der Build rot.

Wie der Code aufgebaut ist, steht im Wiki unter
[Architektur](https://github.com/Fluch-IT-Consulting/rechnungsgenerator/wiki/Architektur),
warum er so ist in den [ADRs](docs/adr), und was ein Begriff bedeutet im
Glossar [CONTEXT.md](CONTEXT.md).

## Lizenz

Apache-2.0, siehe [LICENSE](LICENSE) und [NOTICE](NOTICE).

Der Generator ist eine Anwendung der Norm EN 16931-1 und der Technischen
Spezifikation CEN/TS 16931-2. Er gibt Informationen aus diesen
Veröffentlichungen wieder, darunter ihre Kennungen und ihr Datenmodell, mit
Erlaubnis von CEN und DIN als Inhabern des Copyrights; siehe die
[Nutzungsrechte für den ZUGFeRD-Standard](https://www.ferd-net.de/ueber-uns/ressourcen-1/veroeffentlichungen/haftungsausschluss-und-nutzungsrechte)
und [NOTICE](NOTICE). Den Text der ZUGFeRD-Spezifikation gibt das Repository
nicht wieder; ADRs und Issues verweisen auf Kapitel und Regelkennungen.

Die mitgelieferten Bibliotheken stehen unter eigenen Lizenzen – Apache-2.0,
MPL-2.0 (Saxon-HE, Rhino), BSD-3-Clause und CDDL mit Classpath-Exception; für
veraPDF ist von den beiden angebotenen Fassungen MPL-2.0 gewählt, weil GPLv3
auf das Ganze durchschlüge. Keine davon verlangt, den eigenen Quelltext
offenzulegen: Sie alle binden je Datei, und keine dieser Dateien ist hier
geändert.
