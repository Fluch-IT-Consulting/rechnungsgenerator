# Werkzeuge und die Strecke zum PDF werden nach Art geschnitten

Löst ADR-0029 ab.

Eine Klasse liegt in dem Paket ihrer Art, nicht in dem Paket des Kommandos,
das sie braucht. Neben den Kommandos und dem Kern `core` gibt es zwei solche
Arten: den Rand `toolchain` und die Strecke `pdf`.

| Paket | Art | Inhalt |
|---|---|---|
| `toolchain` | Basis des Rands | `ToolchainException`, `XmlParser` |
| `toolchain.process` | Adapter auf ein Programm | `ProcessRunner`, `ExternalTool`, `ToolResult`, `LuaLatex`, `VeraPdf` |
| `toolchain.validation` | Prüfer | `PdfAValidator` mit `BuiltInPdfAValidator` und `ExternalPdfAValidator`, `PdfAProfile`, `EInvoiceValidator` samt Ergebnis |
| `pdf` | Eingang der Strecke | `InvoicePdf` |
| `pdf.render` | LaTeX aus der `AcceptedInvoice` | `InvoiceRenderer`, `Template`, `DesignFolder` und Verwandte |
| `pdf.einvoice` | XML der E-Rechnung | `CiiWriter` |
| `pdf.typesetting` | Satz und Einbetten | `Typesetter` samt `LuaLatexTypesetter`, `PdfSources`, `LatexCompiler`, `EInvoiceEmbedder` |
| `pdf.sheet` | das gesetzte PDF zurückgelesen | `Sheet`, `MandatoryDetails`, `Spelling` |

- **Der Rand kennt das Projekt nicht.** `toolchain.process` importiert nur
  aus der Basis, `toolchain.validation` aus `toolchain.process` und der Basis.
- **Die Strecke kennt Kern und Rand, aber kein Kommando.** Sie führt von der
  `AcceptedInvoice` zum gesetzten und zurückgelesenen PDF; `pdf.typesetting`
  importiert nur aus dem Rand.
- **Ein Kommando importiert aus seinem Paket, der Strecke, dem Rand und dem
  Kern, nie aus einem anderen Kommando.** `erzeuge` (`generate`) und
  `design pruefen` (`design`) teilen sich die Strecke über `InvoicePdf`; `xml`
  importiert nur aus `toolchain.validation` und der Basis.

Maßgeblich ist die Tabelle in `PackageStructureTest`.

Ein Adapter auf ein Programm kennt dessen Protokoll: Name,
Installationshinweis, Parameter, die Bedeutung der Exitcodes und wo das
Ergebnis steht. Was das Ergebnis bedeutet, entscheidet der Aufrufer. `VeraPdf`
liefert Urteil und Bericht, `ExternalPdfAValidator` liest daraus die
Verstöße. `LuaLatex` liefert je Lauf, ob er scheiterte, und das Protokoll;
`LatexCompiler` zählt die Läufe, liest das Protokoll (ADR-0040) und baut die
Meldung.

## Warum

**Nach Verbraucher zieht eine Klasse um, sobald ein zweites Kommando sie
braucht.** Die Art einer Klasse ändert sich nicht, wenn ein Kommando
dazukommt. Zweimal ist das passiert: Die Prüfer zogen mit `xml` aus
`erzeuge` in den Rand, und Satz und Einbetten zogen mit `design pruefen`
(#624) aus `generate` in die Strecke.

**Die Strecke ist eine eigene Art.** In den Rand gehört sie nicht, denn sie
kennt den Kern; in den Kern nicht, denn sie kennt LaTeX und PDF. Hinein kommt
nur, was auf dem Weg zum geprüften PDF liegt. Was zwei Kommandos sonst teilen,
macht `pdf` nicht zum Ort dafür.

**Ein Eingang für die Strecke.** Was `erzeuge` und `design pruefen` gleich tun,
rendern, bei einer E-Rechnung das XML einbetten, setzen und das Netz befragen,
steht einmal in `InvoicePdf`. Was aus PDF/A-Urteil und Lücken folgt,
entscheidet das Kommando (#359). `WorkFiles` bleibt bei `erzeuge`: Seine
Hinweise nennen dessen Schalter `--arbeitsdateien-behalten`.

**Aufruf und Deutung sind getrennt.** Gleichartig an `LatexCompiler` und
`ExternalPdfAValidator` war nur der Aufruf eines Programms über
`ProcessRunner`. Herausgezogen liegt er als `LuaLatex` und `VeraPdf`
beisammen; was deutet, bleibt bei seiner Art, als Satz und als Prüfer. So hat
das Protokoll eigene Tests (`LuaLatexTest`, `VeraPdfTest`), und die deutende
Klasse liest sich ohne Parameter und Exitcodes.

**Unter den Kommandos gibt die Tabelle `toolchain.process` nur `erzeuge`
frei**, für `ExternalTool` und `VeraPdf` hinter `--externe-pdfa-pruefung`.
In der Strecke braucht ihn `pdf.typesetting` für `LuaLatex`. `xml` und
`design` kommen an den Satz nur über die Strecke.

## Verworfen

- **Der Schnitt nach Verbraucher.** Siehe oben.
- **Nur `pdf.typesetting` aus `generate` herausziehen.** `design` importierte
  dann `render`, `einvoice` und `sheet` weiter aus `generate`.
- **Die vier Pakete der Strecke einzeln auf oberster Ebene.** Neben den
  Kommandos sähen sie aus wie welche; das Elternpaket hält die Strecke
  beisammen wie `core` den Kern und `toolchain` den Rand.
- **`design pruefen` im Paket `generate`.** Jedes Kommando hat sein Paket.
- **`EInvoiceEmbedder` in `pdf.einvoice`.** `einvoice` liest die
  `AcceptedInvoice`; das wäre ein Schnitt nach Thema statt nach Art, und der
  Satz hinge über `einvoice` am Kern.
- **Nach Bibliothek schneiden**, etwa `EInvoiceValidator` und
  `EInvoiceEmbedder` zusammen, weil beide Mustang ansprechen. Der eine prüft,
  der andere bettet ein; welche Bibliothek das tut, ist keine Art.
- **`VeraPdf` bekommt das `PdfAProfile`.** `toolchain.process` importiert
  nicht aus `toolchain.validation`; das Profil kommt als Kürzel für `-f`.

## Konsequenzen

- **Ein neues Paket kommt in die Tabelle von `PackageStructureTest`**, und
  seine Art entscheidet, wo es liegt.
- **Das Test-Tag `Toolchain` und `ToolchainIntegrationTest` behalten ihren
  Namen.** Sie bedeuten „braucht die Werkzeuge“, nicht das Paket.
- **Die Tests der Deutung laufen durch den Adapter.** `LuaLatex` und `VeraPdf`
  sind Klassen, keine Naht. `LatexCompilerTest` und `ExternalPdfAValidatorTest`
  bereiten deshalb einen Prozesslauf für `FakeProcessRunner` vor, keinen
  `LuaLatexRun` oder `VeraPdfReport`. Ändert sich das Protokoll, werden auch
  sie rot.
- **Nicht Teil dieses Schnitts:** eine gemeinsame Form für Adapter auf ein
  Programm und `LatexCompiler(LuaLatex(ExternalTool))` hereinzureichen
  (`docs/notizen/2026-09-14-umbauten-vor-dem-wachsen.md`, Punkt 2).

## Aus ADR-0029

Inhaltlich bleibt alles, was heute gilt; der Nachtrag steht jetzt im Text.
Weggefallen sind:

- **„Satz und Einbetten bleiben beim Verbraucher“** samt der Zeile
  `generate.typesetting` in der Tabelle. Seit #624 liegen sie in
  `pdf.typesetting`.
- **Der Bezug auf ADR-0023**, dessen Schnitt nach Verbraucher ADR-0029
  aufhob. ADR-0023 ist durch ADR-0034 und ADR-0035 abgelöst, und die kennen
  diesen Schnitt nicht mehr.
- Geschichte: der Umzug der Prüfer aus `generate.toolchain`, die Umbenennung
  in `generate.typesetting` und die Zeilen, die `PackageStructureTest` damals
  bekam.

Entschieden im Architektur-Review vom 30.09.2026, umgesetzt in #477, ausgebaut
in #624.
