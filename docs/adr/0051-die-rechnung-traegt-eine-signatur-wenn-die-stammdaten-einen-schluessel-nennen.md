# Die Rechnung trägt eine Signatur, wenn die Stammdaten einen Schlüssel nennen

Nennen die Stammdaten unter `signatur` einen Schlüssel, signiert `erzeuge`
jede Rechnung, mit und ohne `--zugferd`:

```yaml
signatur: signatur.p12
```

Der Pfad gilt relativ zu den Stammdaten wie beim Logo (ADR-0046). Die Datei
ist ein PKCS#12 mit genau einem Schlüssel samt Zertifikat, RSA oder EC; ihr
Passwort steht in der Umgebungsvariablen
`RECHNUNGSGENERATOR_SIGNATUR_PASSWORT`. Ohne Eintrag wird nicht signiert, und
alles bleibt wie zuvor. `erzeuge` läuft dann so:

1. Gleich nach den Stammdaten öffnet es den Schlüssel. Es bricht vor dem Satz
   ab, wenn die Datei oder die Variable fehlt, das Passwort nicht passt, die
   Datei keinen oder mehr als einen Schlüssel enthält, das Zertifikat
   abgelaufen oder noch nicht gültig ist oder der Schlüssel weder RSA noch EC
   ist. Die Meldung nennt Stammdaten und Datei.
2. Setzen, PDF/A-Prüfung und Pflichtangaben-Netz laufen wie bisher.
3. `PdfSigner` hängt an das geprüfte PDF eine unsichtbare Signatur als
   inkrementelles Update.
4. Das signierte PDF prüft dieselbe Wahl des Prüfers gegen dasselbe Profil,
   eingebaut oder mit `--externe-pdfa-pruefung` veraPDF als Programm
   (ADR-0047). Ein ungültiges kommt nicht ans Ziel.
5. Die Ausgabe nennt nach dem Urteil das Zertifikat, und bei einem selbst
   ausgestellten sagt ein Hinweis, dass ein Reader die Identität nicht
   bestätigen kann.

`abschlaege`, `design pruefen` und `xml` signieren nicht und brauchen kein
Passwort. Die ersten beiden lesen dieselben Stammdaten, aber `YamlLoader` löst
nur den Pfad auf, den Schlüssel öffnet erst `erzeuge`; `xml` liest keine
Stammdaten.

Die Signatur folgt dem PAdES-Basisprofil B-B (EN 319 142-1): `/SubFilter
ETSI.CAdES.detached` unter `/Filter Adobe.PPKLite` und SHA-256. Signiert sind
die Attribute content-type, message-digest, cms-algorithm-protection
(RFC 6211, von BouncyCastle) und signing-certificate-v2 mit Hash, Aussteller und
Seriennummer des Zertifikats, nicht aber signing-time. Den Zeitpunkt trägt
`/M` der Signatur. Kein Zeitstempel, kein `/Cert`, keine
Zertifizierungssignatur.

## Was der Durchstich klärt

- **Das signierte PDF bleibt ein gültiges PDF/A-1b, mit `--zugferd` ein
  PDF/A-3u**, beim eingebauten Prüfer wie bei veraPDF 1.30.4 als Programm.
  `SignedInvoiceTest` hält beides fest, das Programm nur, wo es installiert
  ist.
- **Das unsignierte PDF steht Byte für Byte am Anfang des signierten**, auch
  das eines eigenen Laufs ohne Schlüssel. Der Abgleich über die Prüfsumme
  (ADR-0045) bleibt damit möglich, über die ersten Bytes in der Länge des
  unsignierten PDF. Der Konflikt mit der Reproduzierbarkeit, den
  `docs/notizen/2026-09-14-pdf-signieren.md` sah, ist entschärft: Was der
  Satz liefert, ist reproduzierbar wie zuvor; von Lauf zu Lauf ändert sich
  nur das angehängte Update.
- **`pdfsig` (poppler 26.09) hält die Signatur für gültig** und meldet den
  Aussteller des selbst ausgestellten Zertifikats als unbekannt.
- **Adobe Acrobat Reader zeigt, was die Signatur verspricht, und nicht
  mehr.** Gemessen am 05.12.2026 an PDF/A-1b und E-Rechnung mit einem
  Zertifikat aus `keytool`: Auf der Seite steht nichts; das
  Unterschriftenfenster meldet „Signature validity is unknown“, das Dokument
  sei seit dem Signieren unverändert, die Identität unbekannt, weil das
  Zertifikat nicht unter den vertrauenswürdigen steht, und die Zeit komme von
  der Uhr des Signierenden. Ist im signierten Bereich ein einziges Byte
  geändert, meldet es „Signature is invalid: Document has been altered or
  corrupted since it was signed“.
- **Die macOS-Vorschau zeigt nichts zur Signatur**, am selben Tag an
  denselben drei Dateien: keinen Hinweis bei der gültigen, keine Warnung bei
  der veränderten.

## Warum

**Eine Signatur macht eine Änderung am PDF erkennbar.** Anlass ist eine
Rechnung, die per Mail abgefangen wurde; im PDF war die IBAN getauscht, und
der Kunde zahlte an den Betrüger (LG Frankenthal, 3 O 11/26, nicht
rechtskräftig). Das Gericht verlangt Ende-zu-Ende-Verschlüsselung und sagt zur
Signatur nichts. Sie ersetzt die Verschlüsselung nicht, aber ein Empfänger kann
elektronisch prüfen, ob die Rechnung unverändert ist und von wem sie stammt.

**Kein Schalter und kein Unterkommando.** Ein vergessener Schalter ergäbe eine
unsignierte Rechnung zwischen signierten, wie beim verworfenen `--design`
(ADR-0050). Ob signiert wird, entscheidet der Rechnungssteller einmal, in den
Stammdaten.

**Das Passwort nur aus der Umgebung.** Stünde es in den Stammdaten, hätte,
wer die Ablage bekommt, mit dem Schlüssel daneben auch sein Passwort. Eine
Abfrage am Terminal gibt es nicht, weil der `rechnung`-Skill `erzeuge` ohne
Terminal aufruft.

**Der Schlüssel öffnet sich vor dem Satz.** Was an ihm scheitert, ist ein
Fehler der Eingaben wie ein fehlendes Logo, und ein Lauf, dessen Ergebnis sich
nicht signieren ließe, wäre vergeudet. `SigningKey.open` prüft deshalb alles,
woran das Signieren scheitern könnte, auch die Art des Schlüssels.

**Signiert wird hinter dem `Typesetter`, nicht in ihm.** Dessen Naht
verspricht ein geprüftes PDF, kein unterschriebenes. Signiert wird erst, was
PDF/A-Prüfung und Pflichtangaben-Netz bestanden hat; das Netz läuft danach
nicht noch einmal, denn die Signatur setzt nichts auf das Blatt.

**Das signierte PDF wird noch einmal geprüft.** Das Update schreibt den
Katalog, die erste Seite und das Signaturfeld neu, dazu eine neue zweite
Hälfte der Trailer-ID. Ob das Ergebnis noch PDF/A ist, sagt nur der Prüfer.

**Der Signierer liegt im Rand, in `toolchain.signing`.** Er bekommt ein PDF
und einen Schlüssel und kennt vom Projekt nur `ToolchainException`. In die
Strecke `pdf` gehört er nicht, denn sie endet am geprüften PDF (ADR-0049). Was
die Stammdaten sind und wie die Variable heißt, weiß nur `erzeuge`;
`SigningKeyException` sagt nur, was mit der Datei ist.

**PDFBox und BouncyCastle.** PDFBox liegt über Mustang schon im Klassenpfad
und schreibt das Update; `bcpkix-jdk18on` (MIT) baut die CMS-Struktur. Die
Jars bringen ihren Lizenztext selbst mit.

**Ohne signing-time.** B-B verbietet das Attribut; der behauptete Zeitpunkt
steht in `/M`. BouncyCastle setzt es von sich aus, und `pdfsig` bemerkt es
nicht: Nachgemessen am 05.12.2026 hielt es eine Signatur samt signing-time für
gültig. `PdfSignerTest` hält deshalb die Form am Signierer fest.

**RSA und EC.** Beide gehen mit SHA-256. Ein späteres Zertifikat aus der AATL
oder ein Siegel kann einen EC-Schlüssel tragen, und dann soll sich nur ändern,
woher der Schlüssel kommt, nicht das Signieren.

## Verworfen

- **Signieren im `Typesetter`.** Siehe oben.
- **Ein Schalter `--signieren` oder ein Unterkommando.** Siehe oben; ein
  Kommando wechselt seine Ausgabe nicht per Schalter (ADR-0003).
- **Das Passwort in den Stammdaten** oder eine Abfrage am Terminal. Siehe
  oben.
- **Eine Naht für Token oder Fernsignaturdienst.** Mit einem einzigen Adapter
  wäre sie vermutet (ADR-0045, „Verworfen“).
- **EdDSA.** RFC 8419 verlangt für Ed25519 in CMS SHA-512, Ed448 rechnet mit
  SHAKE256; beides widerspricht SHA-256.
- **DSA.** FIPS 186-5 erlaubt es nur noch zum Prüfen.
- **RSASSA-PSS.** Ginge mit SHA-256, aber niemand hat einen solchen Schlüssel
  verlangt.

## Konsequenzen

- **Ein selbst ausgestelltes Zertifikat ist Unterbau, nicht Betrieb**,
  solange der Einwand der Notiz trägt: Einem Kunden ohne Vorwissen sagt
  „Identität unbekannt“ nichts, und es wirkt eher verdächtig als gar keine
  Signatur. Ob es taugt, wenn der Kunde das Zertifikat einmal auf anderem Weg
  bestätigt, klärt ein eigenes Issue.
- **Die Signatur schützt nur einen Empfänger, der sie prüft.** Wer die
  Rechnung in der Vorschau öffnet, sieht eine veränderte so wie eine
  unveränderte. Wie der Kunde erfährt, dass er eine Signatur erwarten darf und
  womit er sie prüft, ist eine eigene Frage.
- **Das README nennt die Signatur nicht**, solange sie Unterbau ist. Sein
  Satz, ein wiederholter Lauf ergebe dasselbe PDF Byte für Byte, gilt ohne
  Schlüssel; mit Schlüssel gilt er für das unsignierte PDF davor.
- **Das signierte PDF ist nicht reproduzierbar**, das unsignierte davor
  schon. Wird eine Vergleichsdatei rot, gilt der Abgleich über die Prüfsumme
  für das unsignierte PDF.
- **Die Datei wird rund 20 KB größer**, fast alles Platz für die Signatur in
  `/Contents`.
- **Mit `--externe-pdfa-pruefung` startet veraPDF zweimal.**
- **Die Notiz `docs/notizen/2026-09-14-pdf-signieren.md` fällt weg** (#470);
  ihr letzter Stand steht im Pull Request zu #706. ADR-0034 verweist hierher,
  der Verweis im abgelösten ADR-0023 bleibt.
- **Nicht Teil dieser Entscheidung:** ein Zertifikat aus der AATL, ein
  qualifiziertes Siegel, ein Token über PKCS#11, ein Fernsignaturdienst, ein
  Zeitstempel nach RFC 3161, der macOS-Schlüsselbund statt der Variable, eine
  sichtbare Signatur, eine Zertifizierungssignatur (DocMDP), ein Abgleich des
  Namens im Zertifikat mit dem Rechnungssteller, ein Schlüssel aus
  `einrichten` und das Prüfen einer Signatur, etwa in `xml`.

Durchdacht in der Notiz vom 14.09.2026, entschieden in #706.
