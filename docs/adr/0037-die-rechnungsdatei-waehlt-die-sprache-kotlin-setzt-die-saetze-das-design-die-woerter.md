# Die Rechnungsdatei wählt die Sprache, Kotlin setzt die Sätze, das Design die Wörter

Löst ADR-0025 ab.

Eine Rechnung steht ganz in einer Sprache. Welche, sagt die Rechnungsdatei
neben der Art: `sprache: en-GB`, ohne Eintrag `de-DE`. Die Sprache ist ein Tag
nach BCP 47 mit Variante, `Language` in `core.values`, eine geschlossene Menge
samt `Locale`: `de-DE`, `en-GB` und `en-US`. Jede Rechnungsart, jede
Steuerkategorie und das Skonto gibt es in jeder davon. Was an der Sprache
hängt, steht an drei Orten:

- **Die Sätze mit fachlicher Aussage in Kotlin**, je als `when` über die
  Sprache ohne `else`:
  - Name des Dokuments, Pflichtsatz und Beschriftung des Zeitraums in
    `InvoiceType`;
  - der Vorgabegrund in `TaxCategory`, die Einheiten in `Unit`;
  - der Satz zum Zahlungsziel, Steuerhinweis und Skonto in `ItemBlocks`, die
    Absetzung in `DeductionBlocks`;
  - die Vorgabe des Schlusssatzes in `SellerConfig`.

  Die Daten schreibt `DateFormat` für das Blatt und `PlainText` für das XML.
- **Die Wörter eines Designs in seiner Sprachdatei**, eine je Sprache im
  Ordner des Designs: `designs/helsinki/en-gb.tex` (#621). Sie definiert die
  Beschriftungen als `\wort…` und die Schreibweise der Zahlen (ADR-0021),
  dazu die Währungszeichen (ADR-0026). Der Satz legt sie als `sprache.tex`
  neben die Vorlage, und die Vorlage lädt sie mit `\input{sprache}`. Welche
  Sprachen ein Design spricht, nennt seine `design.yaml` unter `sprachen`
  (ADR-0036). Eine Rechnung in einer anderen bricht beim Laden der Vorlage ab.
- **Der Schlusssatz in den Stammdaten**, als Tabelle je Sprache:
  `schlusssatz: {de-DE: …, en: …}`. Die Schlüssel sind Sprachbereiche, gesucht
  wird erst der genaue Code, dann die Hauptsprache, dann die Vorgabe aus
  Kotlin (`LanguageTable` in `core.localization`).

## Warum

**Die Sprache gehört zum Kunden, das Design zum Rechnungssteller.** Stünde
sie in den Stammdaten, spräche jede Rechnung eines Rechnungsstellers dieselbe
Sprache. In der Rechnungsdatei wandert sie mit, denn der `rechnung`-Skill
nimmt die letzte Rechnung desselben Kunden als Vorlage. Sie steht neben `art`
und nicht beim Kunden, weil sie auch Sätze bestimmt, die mit ihm nichts zu
tun haben.

**Mit Variante, auch im Deutschen.** An der Variante hängt das Datum: `de-AT`
schriebe „Jänner“, `en-US` schreibt den Monat vor den Tag. Kommt eine Variante
dazu, bleibt jede vorhandene Datei gültig und bedeutet dasselbe wie zuvor, so
geschehen mit `en-US` (#407).

**Sätze in Kotlin, Wörter im Design**, die Grenze aus ADR-0017. Ob
„Rechnungsnr.“ oder „Rechnungsnummer“ dasteht, entscheidet das Design:
helsinki schreibt „Quantity“, prag in seiner schmalen Spalte „Qty“. Ein Satz,
der etwas Rechtliches sagt, hat dagegen genau einen Wortlaut, und der gehört
nicht in jede Vorlage einzeln. Die Sätze stehen in den Fachkatalogen, die
ihren Wortlaut tragen (#312), und die Notiz der E-Rechnung braucht dieselben
Sätze wie das Blatt.

**Ein `when` ohne `else` statt einer Tabelle zum Nachschlagen.** Eine neue
Sprache übersetzt erst, wenn jeder Satz einen Wortlaut hat, wie `InvoiceType`
ohne Vorgabewerte (ADR-0009). Für die Sprachdateien gibt es keinen Compiler:
`Template.of` prüft Vorlage und Sprachdatei zusammen auf jedes Makro des
Renderers und ein Währungszeichen für jede Währung unter `waehrungen`
(ADR-0038), und für die eingebauten Designs hält ein Test, dass alle
Sprachdateien eines Designs dieselben Makros definieren.

**Die Pflichtsätze sagen Glied für Glied dasselbe.** Sie stehen je Art als
Parameter `germanMandatoryNote` und `englishMandatoryNote` in `InvoiceType`,
ohne Vorgabe (ADR-0009): Wer den einen ändert, hat den anderen vor Augen.

**Die Varianten teilen sich jeden Zweig, außer dem langen Datum.** Jedes
`when` nennt `BRITISH_ENGLISH, AMERICAN_ENGLISH ->`. Auseinander gehen sie
allein im ausgeschriebenen Datum, „August 14, 2026“ statt „14 August 2026“:
auf dem Blatt, in der Notiz der E-Rechnung und im Betreff der Metadaten. Das
kurze Datum ist in beiden ISO 8601. Damit sich beide einen Satz teilen
können, steht ein Datum in einem englischen Satz am Satzende oder vor einem
Komma: Mitten im Satz verlangte das Amerikanische nach dem Jahr ein Komma.
So endet der Storno-Satz mit „… dated ….“

**Jede Variante hat ihre Sprachdatei**, auch wenn sie jedes Wort einer
anderen übernimmt. Ein Rückfall auf die britische ließe eine fehlende
Übersetzung verschwinden. „Kind regards“ und „VAT“ stehen auch auf `en-US`:
Die Grußformel ist dort gebräuchlich, und auf dem Blatt steht die deutsche
Umsatzsteuer, für die „VAT“ der eingeführte Begriff ist.

**Die Schlüssel des Schlusssatzes sind Sprachbereiche.** `sprache:` sagt, in
welcher Sprache eine Rechnung *ist*; ein Schlüssel der Tabelle sagt, für
welche Rechnungen ein Satz *gilt*. Ein `en:` gilt so für jede Variante. Seitwärts
wird nicht gesucht, `en-US` fällt nie auf `en-GB`. Erlaubt sind nur
unterstützte Sprachen und ihre Hauptsprache, denn ein Satz, den keine
Rechnung je verwendet, wäre ein stiller Fehler wie ein vertippter Schlüssel.
Fehlt ein Satz, gilt die Vorgabe der Sprache: Ein allgemeiner Dank schadet
nicht, und in der falschen Sprache steht er so nie da.

**Die Anschrift folgt dem Land des Kunden, nicht der Sprache** (#521): eine
Anschrift in den USA lautet `San Francisco, CA 94105`, auch auf einer
Rechnung in `en-GB`. Der Bundesstaat steht in `ort`. Den Namen des Landes
schreibt das JDK in der Sprache der Rechnung (#374): „UNITED KINGDOM“.

**Eine englische Schlussrechnung darf deutsch gestellte Abschläge
absetzen.** Die Nummern hängen an keiner Sprache, die Daten stehen im Block
`abschlaege` als Werte und erscheinen in der Sprache der Schlussrechnung.

**Was sich an den Rechnungssteller richtet, bleibt deutsch**: Befunde,
Meldungen, die Schlüssel und Werte der YAML-Dateien, `einheit: Std.` auch
auf einer englischen Rechnung. Ebenso der Jobname: Er bildet die DocumentID
(ADR-0005) und soll nicht an der Sprache hängen, deshalb hat
`InvoiceType.documentName` ohne Sprache den deutschen Namen.

**BT-33 bleibt deutsch**, auch im XML einer englischen E-Rechnung:
„Registergericht …“ beschreibt einen deutschen Rechnungssteller nach
deutschem Registerrecht. Sonst folgt das XML der Sprache nur in seinen
Freitexten: Einleitung, Bemerkung, Pflichtsatz und Befreiungsgrund.

## Die englischen Wortlaute

**Die Begriffe sind Entscheidungen, keine Übersetzungen**, und stehen mit
„Vermeiden“ im Glossar. Die Gründe in Kürze:

- *Partial invoice*, wie Code 326 heißt, nicht *Interim* oder *Progress
  invoice*: Die klingen nach einem Abschlag.
- *Advance payment invoice* und *advance payment*, wie
  `SpecifiedAdvancePayment` im XML, nicht *Prepayment*, obwohl Code 386 so
  heißt: *Prepayment* ist die Vorauszahlung, die auch das Deutsche meidet.
- *Cancellation invoice*, nicht *Credit note* (Code 381, ADR-0006) und nicht
  *Corrected invoice*: Das behauptete eine Rechnungskorrektur. *Self-billing*
  bleibt, wie die *Gutschrift*, der Rechnung des Leistungsempfängers
  vorbehalten.
- *Balance due* für den Restbetrag, nicht *Amount due*: Das wäre der ganze
  Rechnungsbetrag.
- *Provided* und nicht *supplied*: Die *supply* ist ein Begriff des
  britischen VAT.

**AE heißt „Reverse charge“, der Begriff der Verwaltung.** §14a Abs. 1 und 5
UStG verlangen den Hinweis „Steuerschuldnerschaft des
Leistungsempfängers“. Statt seiner lässt die Verwaltung den Begriff zu, den
Art. 226 Nr. 11a MwStSystRL in der jeweiligen Sprachfassung verwendet
(Abschnitt 14a.1 Abs. 6 und Anlage 8 UStAE, eingefügt mit BMF vom
17.09.2025 – III C 2 - S 7290/00003/003/013). Für Englisch nennt Anlage 8
„Reverse charge“, und genau das steht da, ohne Zusatz, auf dem Blatt wie im
XML (BT-120). Eine eigene Übersetzung wäre ein Wortlaut, den keine Liste der
Verwaltung kennt.

**K und G in den Wörtern der Richtlinie.** Einen Wortlaut schreibt niemand
vor; der Grund darf umgangssprachlich stehen (Abschnitt 14.5 Abs. 20 UStAE),
muss aber fachlich dasselbe sagen wie der deutsche. K heißt „Exempt
intra-Community supply of goods“, G „Exempt export of goods“: „exempt“ aus
Art. 226 Nr. 11, „intra-Community supply“ aus Art. 138, „of goods“, weil beide
eine Lieferung sind. Nicht „zero-rated“, wie das britische VAT beide nennt:
Das ist hier die Kategorie Z.

**Skonto ohne vorgeschriebenen Wortlaut** (Abschnitt 14.5 Abs. 19 UStAE),
gleich gebaut wie der deutsche Satz: „… an early payment discount of 2% may
be deducted …“. „of 2%“, weil der Artikel vor der Zahl an ihrer Aussprache
hinge (a 2%, an 8%). Nicht *Prompt payment discount*: Damit verbindet HMRC
eigene Regeln.

## Eine neue Sprache

Sie braucht einen Eintrag in `Language`, einen Wortlaut in jedem `when`, je
eingebautem Design eine Sprachdatei samt Eintrag unter `sprachen` und den
Wörtern unter `pruefung`, eine Vorgabe des Schlusssatzes und ihre
Schreibweisen im Pflichtangaben-Netz (`Spelling`).

**Kommt sie schrittweise, bringt sie ihr Gerüst mit**: eine Regel, die
ablehnt, was sie noch nicht kann, werfende Zweige für die fehlenden Sätze und
einen Test, der beide zusammenhält. Er setzt jedes Beispiel in der neuen
Sprache und verlangt entweder allein diesen Abbruch oder ein geprüftes PDF.
Ableiten lässt sich die Regel aus den Zweigen nicht, denn ein Teil der Sätze
steht in der Strecke (`pdf.render`), die der Kern nicht kennt. Ein leerer
Satz statt des Wurfs fehlte still auf dem Blatt. Ist die Sprache vollständig,
fällt das Gerüst wieder weg; eine Regel, die nie anschlägt, wäre Pflege ohne
Nutzen.

## Was die Tests halten

- **Jede Sprache hat einen Vorgabegrund genau für die Kategorien, die einen
  mitbringen** (`TaxCategoryRulesTest`). Darauf verlässt sich
  `BEFREIUNGSGRUND_FEHLT`, das `TaxCategory.hasDefaultReason` ohne Sprache
  fragt.
- **Jede Kategorie mit Vorgabegrund hat eine Beispielrechnung**
  (`taxCategoryExamples`): `reverse-charge.yaml`, `innergemeinschaftliche-
  lieferung.yaml` und `ausfuhr.yaml`, je ohne `sprache` und ohne eigenen
  Grund. Dass jede in jeder Sprache ohne Abbruch durchrechnet, prüft
  `TaxCategoryRulesTest` auch ohne die Werkzeuge (#427).
- **Das Pflichtangaben-Netz** setzt die Beispiele je Art und je Kategorie in
  jeder Sprache, indem es `sprache:` voranstellt: auf Deutsch im
  `PflichtangabenArtenTest`, auf Englisch in beiden Varianten im
  `PflichtangabenEnglischTest`. Der Vorgabegrund steht dort wörtlich
  (`defaultReasonOnSheet`), nicht aus `TaxCategory` gelesen; sonst sähe das
  Netz einen falschen Wortlaut als richtig an.
- **Die Vergleichsdateien**: je Art `<art>-en-gb-inhalt.tex` und
  `<art>-en-us-inhalt.tex`, je Design ein Volltext der englischen und der
  amerikanischen Rechnung und `englische-rechnung-erwartet.xml`. Ein eigenes
  XML für `en-US` gibt es nicht; es unterschiede sich allein im Datum des
  Pflichtsatzes, und das prüft Mustang am Storno auf `en-US`.

## Verworfen

Die ganze Abwägung steht in #375. Kurz:

- **Ein zweisprachiges Blatt**, „Rechnung / Invoice“. Die Positionen schreibt
  der Rechnungssteller trotzdem in einer Sprache, und jede Beschriftung würde
  doppelt so lang.
- **Die Sprache in den Stammdaten** oder **als Design** (`helsinki-en`). Das
  eine machte jede Rechnung eines Rechnungsstellers gleichsprachig, das
  andere verdoppelte das Satzbild und vermischte zwei Achsen.
- **Die Beschriftungen aus Kotlin**, als Platzhalter. Der Renderer entschiede
  über den Wortlaut eines Designs (ADR-0017).
- **Eine Bedingung in der Vorlage**, `\ifstrequal{<<SPRACHE>>}{en-GB}{…}{…}`:
  eine Bedingung über `\ifblank` hinaus, die ADR-0017 ausschließt.
- **`ResourceBundle` für die Sätze.** Ein fehlender Schlüssel fiele erst zur
  Laufzeit auf, und die Sätze entstehen aus Fragmenten in je Sprache anderer
  Reihenfolge.
- **`Locale.lookupTag` für die Kette des Schlusssatzes.** Sie ist zwei
  Glieder lang, und welche Schlüssel es gibt, soll die geschlossene Menge
  sagen und nicht die Nachsicht des JDK.
- **Eine Sprachdatei für alle Designs.** Dann wählte nicht mehr das Design
  seine Wörter.
- **Ein Rückfall einer Variante auf eine andere**, etwa `en-US` auf `en-GB`,
  bei Sprachdatei oder Schlusssatz. Siehe oben.
- **Die Pflichtsätze als `LanguageTable`.** Die Tabelle ist für Texte des
  Rechnungsstellers gebaut, bei denen eine fehlende Sprache gewollt ist; beim
  Pflichtsatz wäre sie ein stiller Fehler. `null` hieße dort zugleich
  „vergessen“ und „diese Art hat keinen“, und die Vollständigkeit hielte eine
  Prüfung zur Laufzeit statt des Compilers.
- **Ein eigener amerikanischer Pflichtsatz** für das Komma nach dem Jahr: ein
  dritter Parameter je Art für ein Satzzeichen, und zwei englische Sätze, die
  leichter auseinanderlaufen als einer.
- **Ein deutscher Zusatz oder eine Erklärung zu „Reverse charge“**, und eine
  eigene Übersetzung des Hinweises aus §14a. Siehe oben.
- **Das Gerüst einer schrittweisen Sprache stehen lassen**, als Vorrat für die
  nächste. Siehe „Eine neue Sprache“.

## Konsequenzen

- **Ein neues Design** braucht je Sprache, die es nennt, eine Sprachdatei mit
  denselben Makros wie die übrigen und unter `pruefung` die Wörter dieser
  Sprache.
- **Eine neue Kategorie mit Vorgabegrund** bringt eine Beispielrechnung mit,
  die das Netz in jeder Sprache setzt.
- **Das Netz setzt jedes Beispiel dreimal**, je Sprache einmal; eine neue
  Sprache verlängert den vollen Build entsprechend.

## Aus ADR-0025

Inhaltlich bleibt alles, was heute gilt. Weggefallen ist nur Geschichte:

- die Einführung in Schritten mit `SPRACHE_NOCH_NICHT_MOEGLICH`,
  `Language.notYet` und `LanguageRules`, die mit #406 wieder entfielen; das
  Muster dahinter steht unter „Eine neue Sprache“;
- die Pixelgleichheit der deutschen Rechnungen bei der Einführung, die
  gebrochenen Stammdaten mit `schlusssatz:` als Text und die Dauer des Builds;
- die Dateinamen `helsinki-en-gb.tex`: Seit #621 liegt jede Sprachdatei im
  Ordner ihres Designs.

Entschieden in #375 und #377, ausgebaut in #405, #406, #407, #427 und #521.
