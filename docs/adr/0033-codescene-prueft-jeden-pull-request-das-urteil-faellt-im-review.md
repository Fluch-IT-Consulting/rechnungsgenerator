# CodeScene prüft jeden Pull Request, das Urteil fällt im Review

Jeder Pull Request bekommt eine **Delta-Analyse von CodeScene**. Die
GitHub-App von CodeScene ist auf dem Repository installiert, auf codescene.io
ist ein Projekt mit eingeschalteter PR-Integration angelegt, und das Ergebnis
steht als Check am Pull Request.

- **Die Quality Gates stehen im Repository**, in
  `.codescene/custom-quality-gates.json`: das Profil
  `clean_code_collective` für jede Datei. Damit ist jede gesunkene Code
  Health ein Befund, auch im Testcode, wie es #576 für den Agenten verlangt.
  CodeScene liest die Datei aus dem Zweig des Pull Requests; eine Änderung an
  ihr wirkt also schon im Pull Request, der sie ändert.
- **Der Check ist keine Pflicht für den Merge.** Ein roter Check ist eine
  Frage und keine Aufgabe, wie ein gesunkener Wert beim CodeHealth-MCP
  (#576). Verlangt ein ADR die Form, bleibt sie, und der Pull Request nennt
  den Befund und das ADR; sonst behebt ihn die Änderung.
- **Der Check ersetzt den MCP nicht.** Der MCP sagt es dem Agenten, solange
  er ändert; der Check sagt es dem Review, wer auch immer geändert hat.

## Warum

**Der MCP ist eine Gewohnheit und kein Netz.** Er ist benutzerweit
eingehängt, nicht im Repository (#576). In einer Cloud-Sitzung fehlt er, und
ein Commit von Hand geht an ihm vorbei. Am Pull Request sah bisher niemand,
ob eine Änderung eine Datei verschlechtert.

**Die App ist der kleinste Schritt.** Sie braucht im Repository nur die
Datei der Quality Gates, kein Secret und keinen Job in der CI. Das Repository
ist öffentlich, und CodeScene ist für Open Source kostenlos.

**Die Gates im Repository**, weil sie Regeln sind wie die von ktlint: Eine
Änderung an ihnen geht durch das Review und steht in der Historie. In der
Oberfläche von codescene.io änderte sie sich still.

**`clean_code_collective` und nicht `bare_minimum`.** Das kleinere Profil
schlägt nur bei kritischen Regeln und bei Hotspots an. #576 fragt nach jeder
gesunkenen Datei, und von der Gewohnheit des Agenten soll der Check nicht
abweichen.

## Verworfen

- **Der Check als Pflicht im Schutz von `main`.** Manche Form verlangt ein
  ADR, etwa das `when` ohne `else` über `TemplateValue` (ADR-0017). Ein
  Pflicht-Check zwänge dazu, den Befund je Pull Request in CodeScene zu
  unterdrücken, und das Urteil stünde dann dort statt im Review.
- **Die CodeScene-CLI in GitHub Actions** (`cs delta main`). Sie braucht ein
  Zugangs-Token als Secret, einen zweiten Weg zur selben Analyse und eine
  Klärung der Lizenz für die CI. Die App liefert dasselbe Urteil ohne all das.
- **Abgeschaltete Regeln in `.codescene/code-health-rules.json`.** Aus dem
  Grund, den ADR-0032 nennt: Eine Liste stillgelegter Befunde sieht aus wie
  ein Netz und hält keines.
- **Getrennte Gates für `src/main` und `src/test`.** Das Ziel 9.5 aus
  ADR-0032 ist ein Anheben des Bestands, und das prüft keine Delta-Analyse;
  das Absichern gilt für jede Datei gleich.

## Konsequenzen

- **Ohne CodeScene-Konto ändert sich nichts** am Bauen und Testen. Fehlt
  der Check, ist die App nicht installiert oder codescene.io nicht
  erreichbar; die CI bleibt davon unberührt.
- **Die Notiz `docs/notizen/2026-09-23-statische-analyse.md` bleibt offen.**
  Sie fragt nach detekt oder SonarQube Cloud im Build; CodeScene misst etwas
  anderes und entscheidet sie nicht.
- **`CLAUDE.md` nennt den Check** unter „Umgebung“, neben dem MCP.

Entschieden am 01.12.2026 in #627.
