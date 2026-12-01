# Mutationstests: Wie stark sind die Tests im Kern?

Notiz vom 01.12.2026. **Hier wird nichts entschieden.** Anlass war ein
Architektur-Review: 979 Tests sagen, wie viel geprüft wird, nicht, ob ein
falscher Rundungsmodus oder ein vertauschtes `<` auffiele. Gemessen wurde
einmal, mit Pitest, lokal und ohne Eintrag im Build.

Die Frage war nicht, wie hoch der Wert ist, sondern ob ein überlebender
Mutant auf eine Lücke zeigt, die keines der vorhandenen Netze schließt.

## Gemessen am 01.12.2026

Pitest 1.30.2 mit den Vorgabe-Mutatoren, über `core/values`,
`core/calculation` und `core/rules`, gegen alle Tests ohne Tag `Toolchain`.

| | Mutanten | erkannt | überlebt | ohne Abdeckung |
|---|---:|---:|---:|---:|
| `core/rules` | 248 | 237 | 2 | 9 |
| `core/values` | 110 | 106 | 3 | 1 |
| `core/calculation` | 52 | 51 | 1 | 0 |
| **zusammen** | **410** | **394 (96 %)** | **6** | **10** |

Die Tests decken 99 % der Zeilen des Kerns ab, und von den abgedeckten
Mutanten erkennen sie 99 %. Jede umgedrehte Bedingung (210) fiel auf. 42
Mutanten liefen in die Zeitüberschreitung; Pitest zählt sie als erkannt,
meist eine Schleifenbedingung wie die von mod 97.

Die 16 übrigen, nach Art:

- **Vom Compiler eingefügt (7)**: drei Null-Prüfungen
  (`checkNotNullExpressionValue`) und vier `throwIndexOverflow` aus
  `forEachIndexed`, das erst ab 2³¹ Elementen wirft. Keiner.
- **Getter ohne Aufrufer (7)**: `Finding.message`, `Subject.Item.index` und
  `name`, `Subject.Prepayment.invoiceNumber`,
  `Subject.FromInvoice.invoiceNumber` und `InvoiceNumberPattern.value` liest
  nur die eigene Klasse, über das Feld. Bei `Finding.message` sah es nach
  einer Lücke aus; `describe()` liest aber das Feld, und `MainTest` hält die
  Meldung auf stderr fest. Keiner. `RejectedException.aborts` liest
  niemand; das `val` wäre entbehrlich.
- **Echte Lücken (2)**, behoben in #615: Ein `compareTo` von `Price`, das
  immer 0 liefert, bestand alle Tests, und mit ihm jedes `shouldBe` auf einen
  `Price`, weil `equals` darauf beruht. Ein `describe()` von
  `Subject.WholeInvoice`, das `""` statt `null` liefert, setzte unbemerkt
  `": "` vor jeden Befund zur ganzen Rechnung.

**Ergebnis:** 410 Mutanten, zwei Lücken, beide mit einer Zeile Test zu
schließen. Der Rest ist Lärm aus dem Compiler oder ein Getter, den niemand
ruft.

## Warum nicht im Build

- **Dauer.** Vier Minuten je Lauf mit sechs Threads: 50 Sekunden für die
  Abdeckung, der Rest für 9.710 Testläufe, ein Vielfaches des Builds ohne
  Toolchain.
- **Lärm.** Sieben der 16 übrigen Mutanten kann kein Test erkennen. Ein
  Schwellwert müsste sie mitzählen oder einzeln stilllegen. Das
  Kotlin-Plugin von Arcmutate filtert solche Mutanten, ist aber
  kostenpflichtig.
- **Nahe am Maximum.** Nach #615 zeigt kein überlebender Mutant mehr auf
  eine Lücke. Ein Netz im Build fände nur die Lücken künftigen Codes, und die
  findet auch eine wiederholte Messung.

## Woran sich der Zeitpunkt erkennen ließe

- **An einem Umbau im Kern**, etwa einer neuen Rechnungsart oder einer
  neuen Regelgruppe. Dann die Messung wiederholen; sie kostet fünf Minuten.
- **An einer zweiten Person im Code**, wie bei der statischen Analyse
  (Notiz vom 23.09.2026). Heute fällt eine schwache Prüfung im Review auf.
- **An einem Pitest, der Kotlin ohne Bezahl-Plugin versteht.** Dann ließe
  sich über einen Schwellwert reden.

`generate`, `prepayments` und `toolchain` sind nicht gemessen. Dort halten
Vergleichsdateien, Schematron und das Pflichtangaben-Netz das Ergebnis fest,
und Mutanten am LaTeX-Text fände nur der langsame Teil der Tests.

## So wurde gemessen

In einem Klon außerhalb des Repos. Das Gradle-Plugin `info.solidsoft.pitest`
in 1.15.0, der neuesten Fassung auf Maven Central, bricht unter Gradle 9.9 ab
(`reporting.baseDir`). Im Plugin-Portal steht 1.19.0, nicht ausprobiert.
Gemessen wurde deshalb über die Kommandozeile von Pitest; den Klassenpfad gab
eine Task im Klon aus:

```kotlin
val pitestCli by configurations.creating
dependencies {
    pitestCli("org.pitest:pitest-command-line:1.30.2")
    testImplementation("io.kotest:kotest-extensions-pitest:6.2.7")
}
tasks.register("printClasspaths") {
    dependsOn("testClasses")
    val tc = sourceSets.test.get().runtimeClasspath
    val pc = pitestCli
    doLast {
        file("build/cp-test.txt").writeText(tc.asPath)
        file("build/cp-pitest.txt").writeText(pc.asPath)
    }
}
```

```bash
./gradlew printClasspaths --no-configuration-cache
tr ':' '\n' < build/cp-test.txt > build/cp-test-lines.txt
P=de.fluchitconsulting.rechnungsgenerator
"$JAVA_21" -cp "$(cat build/cp-pitest.txt)" \
  org.pitest.mutationtest.commandline.MutationCoverageReport \
  --reportDir ../report --sourceDirs src/main/kotlin \
  --targetClasses "$P.core.values.*,$P.core.calculation.*,$P.core.rules.*" \
  --targetTests "$P.*" --classPathFile build/cp-test-lines.txt \
  --excludedClasses '*$$serializer,*$WhenMappings,*Test,*Test$*,*CheckHelpersKt*' \
  --excludedMethods 'equals,hashCode,toString,copy,copy$default,component*,serializer,write$Self*' \
  --jvmArgs '-Dkotest.tags=!Toolchain' \
  --threads 6 --outputFormats HTML,XML --timestampedReports=false
```

Unter JDK 21, dem Ziel der Toolchain. Ohne `*Test` in `--excludedClasses`
mutiert Pitest auch die Testklassen, denn sie liegen in denselben Paketen. Im
ersten Lauf kamen so fünf von sechs Mutanten aus dem Testcode, und deren
Zeitüberschreitungen kosteten das meiste der Laufzeit.
