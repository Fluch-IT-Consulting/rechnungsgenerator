# Eigene Designs: Vorlagen, die nicht im Paket liegen

Notiz vom 01.12.2026. **Hier wird nichts entschieden.** Der Generator
taugt für andere Rechnungssteller erst, wenn sie ein eigenes Design
einbinden können, ohne dass es Teil der Distribution wird. helsinki und
prag sind dafür nur zwei Beispiele. Die Notiz hält das Konzept fest und die
Antworten, die Martin im Gespräch auf seine offenen Fragen gegeben hat.
Binden tun sie erst mit dem ADR, das ADR-0011 in diesem Punkt ablöst. Es
entsteht, wenn die ersten Schritte der Umsetzung gezeigt haben, was trägt.

## Wie ein Design heute am Programm hängt

Ein Design ist schon fast reine Vorlage (ADR-0011, ADR-0017). Was es bindet:

| Stelle | Wo | Was sie festlegt |
|---|---|---|
| Registrierung | `Design`, `DesignSerializer` | `Design.BUILT_IN`; `name` ist der Name des Ordners |
| Laden | `DesignFolder` | `design.yaml`, Vorlage und Sprachdatei aus `/designs/<name>/` im Klassenpfad; `DesignFolder.of` liest über eine Funktion, nicht über Pfade |
| Vokabular | `TemplateValue`, `TemplateMacro` | die Naht zwischen Renderer und Vorlage |
| Statische Prüfung | `Template.of(source, languageFile)` mit `TemplateFile` | Grundlage, `\input{sprache}`, Makros, Pflicht-Platzhalter, `ZAHLUNGSANGABE`, `\zeichen…` je `Currency` – als Eingabefehler mit Datei und Zeile |
| Grundlage | `grundlage.sty`, `Foundation` | was kein Design anders setzen darf (ADR-0022) |
| Dateien | `RenderedInvoice.files` | Grundlage, `sprache.tex`, Logo; Schriften lädt die Vorlage per Name aus TeX Live |
| Laufzeit-Netz | `GenerateCommand`, `LatexCompiler` | PDF/A, `Overfull \vbox`, fehlende Zeichen |
| Build-Netz | `TemplateTest`, `InvoiceRendererTest`, `PflichtangabenRun` über `MandatoryDetails` | Pflichtangaben am fertigen PDF, je Art, Sprache, Währung; `MandatoryDetails` liegt schon im Produktionscode (#623) |

Das Pflichtangaben-Netz braucht je Design Wissen, das am PDF nicht
abzulesen ist: die Beschriftungen und den Ort des Schlusssatzes. Beides
steht unter `pruefung` in der `design.yaml`; nur die Seitenzahl je Beispiel
steht noch im Test.

## Das Hindernis

**ADR-0011 hat mitgebrachte Designs verworfen**, weil nur der Build dieses
Projekts prüft, ob ein Design jede Pflichtangabe auf jeder Rechnungsart
setzt. Eine Vorlage kann jeden Pflicht-Platzhalter enthalten und ihn doch
unsichtbar setzen; heraus kommt ein gültiges PDF/A ohne Pflichtangabe.

**Der Vertrag bewegt sich.** #211, #217, #353, #374, #407 und #479 haben ihn
binnen gut zwei Monaten geändert. Heute zieht derselbe PR helsinki und prag
mit; ein fremdes Design zieht niemand mit.

## Das Konzept

- **Ein Design ist ein Ordner in der Ablage**, neben Stammdaten und Logo
  (ADR-0015): `.rechnungsgenerator/designs/<name>/` mit `design.yaml`,
  `vorlage.tex`, einer Sprachdatei je Sprache (`de-de.tex`) und optional
  `dateien/` für Schriften und TikZ-Fragmente. Gewählt wird es wie heute
  mit `design: <name>`.
- **Das Manifest** `design.yaml` nennt `vertrag`, `sprachen`, `waehrungen`
  und unter `pruefung` die Wörter für das Netz. Nur für die genannten
  Währungen braucht die Sprachdatei ein `\zeichen…`; eine Rechnung in einer
  anderen lehnt `WAEHRUNG_NICHT_IM_DESIGN` ab (#625).
- **helsinki und prag haben intern dieselbe Form** (#621), damit es nur
  einen Weg gibt und die eingebauten Designs ihn jeden Tag prüfen.
- **Kein Kotlin-Plugin.** Ein Design bleibt eine Vorlage mit dem Vokabular
  aus ADR-0017; keine eigenen Platzhalter, keine Bedingung über `\ifblank`
  hinaus.
- **Keine Ableitung eines eingebauten Designs.** Sie machte die Interna von
  helsinki zur API. Stattdessen `design neu <name> --von helsinki`: eine
  Kopie, die danach ganz dem Nutzer gehört.
- **Prüfung in drei Stufen.** Statisch beim Laden, als Eingabefehler mit
  Datei und Zeile. Bei jedem `erzeuge` mit eigenem Design
  die Pflichtangaben dieser Rechnung am fertigen PDF; den Text liest PDFBox,
  das über Mustang im Paket liegt. Vollständig mit `design pruefen <name>`
  über einen mitgelieferten Satz Beispielrechnungen. Dafür zieht das Netz
  aus den Tests in den Produktionscode – der größte Schritt.
- **Ein Abdruck des Vertrags** (#622), `DesignContract`: eine Zeile je
  Schlüssel der `design.yaml`, Makro, Platzhalter, `ZAHLUNGSANGABE`,
  Währung, Sprachdatei und je Makro und Paket der Grundlage. Statt einer Prüfsumme liegt der Abdruck
  jeder Version unter `vertrag/<n>.txt`; so nennt die Meldung die Änderungen
  seit der Version des Designs. Ändert er sich, ist ein Test rot, bis die
  Vertragsversion angehoben ist. Geprüft wird `vertrag` vor allen anderen
  Schlüsseln der `design.yaml`.
- **Sicherheit.** Ein Design ist Code wie das Logo-Fragment heute schon.
  `lualatex` läuft dann immer mit `--no-shell-escape`; ob `--safer` den
  Schrift-Cache von luaotfload stört, ist erst zu messen.
- **Kommandos** unter `design`, wie `skill` (ADR-0003, ADR-0030): `neu`,
  `pruefen`, `liste`.

## Was Martin im Gespräch geantwortet hat

| Frage | Antwort |
|---|---|
| Bricht `erzeuge` ab, wenn bei eigenem Design eine Pflichtangabe fehlt? | Ja, wie bei ungültigem PDF/A. |
| Bricht ein Update eigene Designs, oder füllt eine Kompatibilitätsschicht neue Makros? | Es bricht, mit einer Meldung, was sich geändert hat; keine Schicht. |
| Neue Währung, altes Design ohne ihr `\zeichen…`? | Nur Rechnungen in dieser Währung werden abgelehnt, mit Befund. |
| Namensraum? | Kein Präfix. Ein eingebautes Design sticht ein eigenes gleichen Namens; das eigene wird nicht geladen, eine Warnung auf stderr nennt den Ordner. |
| Nur Ablage oder auch benutzerweit? | Zuerst nur die Ablage. |
| Ist das Vokabular jetzt öffentliche API? | Noch nicht. Eigene Designs sind experimentell mit `vertrag: 0`, jedes Release darf brechen. Die Meldung listet die Änderungen maschinell aus den Abdrücken früherer Versionen. Vertrag 1 mit Migrationsnotizen kommt, wenn es Nutzer gibt. |
| Setzt `design pruefen` auch die ZUGFeRD-Variante? | Ja; PDF/A-3u kann anders brechen als PDF/A-1b. |

## Schritte, wenn es so kommt

1. Die Prüfungen von `Template` als Eingabefehler – umgesetzt (#620).
2. helsinki und prag als Ordner mit Manifest – umgesetzt (#621).
3. Vertragsversion, Abdruck-Test, Abdrücke früherer Versionen – umgesetzt (#622).
4. Eigene Designs aus der Ablage laden (#625): Laden aus `designs/<name>/`
   neben den Stammdaten, Warnung bei Namensgleichheit, `-no-shell-escape`
   und `dateien/` und `waehrungen` samt Regel – umgesetzt (#625).
5. Das Netz in den Produktionscode, Text per PDFBox (#623): `Sheet` und
   `MandatoryDetails` in `pdf/sheet` – umgesetzt.
6. Prüfung jeder Rechnung mit eigenem Design; `design pruefen` über
   elf mitgelieferte Beispiele unter `beispiele/` – umgesetzt (#624).
7. `design neu`, `design liste`, Hinweis im `rechnung`-Skill, README nennt
   das Feature experimentell – umgesetzt (#626). Offen: die Wiki-Seite
   „Eigene Designs“ und der Satz in den Release-Notes.

Das ADR, das ADR-0011 in „Mitgebrachte Designs“ ablöst, entsteht vor dem
ersten Release mit eigenen Designs; diese Notiz fällt dann weg (#470).

Nach Schritt 4 ließen sich eigene Designs nutzen, aber ungeprüft. Wegen der
ersten Antwort oben geht ein Release erst nach Schritt 6.
