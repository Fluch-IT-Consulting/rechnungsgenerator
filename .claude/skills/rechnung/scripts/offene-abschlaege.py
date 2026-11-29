#!/usr/bin/env python3
"""Listet die Abschlagsrechnungen eines Kunden, die noch abzusetzen sind.

Durchsucht das Ablageverzeichnis samt Jahresunterordnern nach YAML-Dateien.
Offen ist eine Abschlagsrechnung (art: abschlagsrechnung) des Kunden, die
nicht storniert ist und deren Nummer in keiner gültigen Schlussrechnung unter
abschlaege/rechnungsnummer steht. Ausgabe je Treffer eine Zeile: Nummer,
Datum, Datei – durch Tabulatoren getrennt, nach Nummer sortiert. Beträge gibt
das Skript bewusst nicht aus: Die rechnet der Generator
(rechnungsgenerator abschlaege), nicht dieses Skript.

Widersprüche der Ablage meldet das Skript dabei, weil sie nur beim Lesen eines
ganzen Verzeichnisses auffallen: ein Abschlag, den zwei Schlussrechnungen
absetzen (#67), einer, der storniert ist und trotzdem abgesetzt wird, und
eine Währung, die nicht zu der des anderen Dokuments passt (#409) – eine
Schlussrechnung, die einen Abschlag anderer Währung absetzt, und ein Storno in
anderer Währung als die Rechnung, die es aufhebt.

Stornos zählen mit (#66), in beide Richtungen: Eine stornierte
Abschlagsrechnung ist nichts mehr, was abgesetzt werden könnte, und eine
stornierte Schlussrechnung setzt nichts mehr ab – ihre Abschläge sind wieder
offen. Nur das Skript kann das sehen: Der Generator liest beim Erzeugen eine
einzige Datei (ADR-0001). Was dabei auffällt, steht auf stderr; stdout trägt
nur die Liste.

Aufruf:  offene-abschlaege.py <Ablageverzeichnis> <Kundenname>
"""
import argparse
import dataclasses
import os
import pathlib
import shlex
import sys
import sysconfig


def pyyaml_hint() -> str:
    """Was fehlt, bei welchem Interpreter, und der Befehl, der bei ihm geht (#553)."""
    python = shlex.quote(sys.executable or "python3")
    # An dieser Datei liest auch pip ab, ob es ablehnt (PEP 668), etwa bei
    # Homebrews Python. In einer venv gilt sie nicht.
    marker = os.path.join(sysconfig.get_path("stdlib"), "EXTERNALLY-MANAGED")
    managed = os.path.exists(marker) and sys.prefix == sys.base_prefix
    flags = " --user --break-system-packages" if managed else ""
    return (
        f"Dieses Skript braucht PyYAML, und {python} hat es nicht. "
        f"Installieren mit: {python} -m pip install{flags} pyyaml"
    )


try:
    import yaml
except ImportError:
    print(pyyaml_hint(), file=sys.stderr)
    sys.exit(1)


def as_text(number) -> str:
    # Exakt verglichen wie ABSCHLAG_DOPPELT im Generator (#53). str(), weil YAML
    # eine Nummer wie 123 als Zahl liest, der Generator aber als Text.
    return str(number)


def currency(invoice) -> str:
    # Wie der Generator: ohne Eintrag EUR, ohne Rücksicht auf die Schreibweise.
    return str(invoice.get("waehrung") or "EUR").strip().upper()


def final_invoice_phrase(numbers, adjective: str = "") -> str:
    # Derselbe Abschlag kann in mehreren Schlussrechnungen stehen – dann
    # gehören alle in die Meldung, nicht bloß die erste. Dativ, damit sich der
    # Satzbau der Meldung nicht nach der Anzahl richten muss: "in der
    # stornierten Schlussrechnung X" / "in den stornierten Schlussrechnungen
    # X, Y".
    if len(numbers) == 1:
        return f"der {adjective}Schlussrechnung {numbers[0]}"
    return f"den {adjective}Schlussrechnungen " + ", ".join(numbers)


@dataclasses.dataclass
class Archive:
    prepayment_invoices: list = dataclasses.field(default_factory=list)
    # Nummer der aufgehobenen Rechnung -> Nummer ihres Stornos.
    cancelled_by: dict = dataclasses.field(default_factory=dict)
    # Nummer der Schlussrechnung -> Nummern der darin abgesetzten Abschläge.
    final_invoices: list = dataclasses.field(default_factory=list)
    # Nummer jedes Dokuments -> seine Währung (#409). Ohne Nummer unter dem
    # Dateinamen, wie ihn die Meldungen nennen.
    currency_of: dict = dataclasses.field(default_factory=dict)
    deducted_in: dict = dataclasses.field(default_factory=dict)
    released_by: dict = dataclasses.field(default_factory=dict)
    # Ein Storno wird einmal gemeldet, auch wenn es eine Schlussrechnung über
    # mehrere Abschläge aufhebt.
    reported_cancellations: set = dataclasses.field(default_factory=set)

    def add(self, file, invoice):
        if not isinstance(invoice, dict):
            return

        self.currency_of[as_text(invoice.get("nummer") or file.name)] = currency(invoice)
        invoice_type = invoice.get("art")
        if invoice_type == "abschlagsrechnung":
            self.prepayment_invoices.append((file, invoice))
        elif invoice_type == "schlussrechnung":
            self.add_final_invoice(file, invoice)
        elif invoice_type == "stornorechnung":
            self.add_cancellation(file, invoice)

    def add_final_invoice(self, file, invoice):
        deducted = set()
        for abschlag in invoice.get("abschlaege") or []:
            if isinstance(abschlag, dict) and "rechnungsnummer" in abschlag:
                deducted.add(as_text(abschlag["rechnungsnummer"]))
        self.final_invoices.append((as_text(invoice.get("nummer") or file.name), deducted))

    def add_cancellation(self, file, invoice):
        cancelled = invoice.get("storniert")
        if isinstance(cancelled, dict) and "rechnungsnummer" in cancelled:
            # Ohne eigene Nummer wird der Dateiname genannt: Die Meldung
            # soll das Storno auffindbar machen, auch wenn die Datei noch
            # unfertig ist.
            self.cancelled_by[as_text(cancelled["rechnungsnummer"])] = \
                as_text(invoice.get("nummer") or file.name)

    def split_final_invoices(self):
        for number, deducted in self.final_invoices:
            target = self.released_by if number in self.cancelled_by else self.deducted_in
            for abschlag in deducted:
                target.setdefault(abschlag, []).append(number)

    def check_cancellation_currency(self, cancelled: str):
        cancellation = self.cancelled_by.get(cancelled)
        if not cancellation or cancellation in self.reported_cancellations:
            return
        self.reported_cancellations.add(cancellation)
        if self.currency_of[cancellation] != self.currency_of[cancelled]:
            print(f"Achtung: Das Storno {cancellation} steht in {self.currency_of[cancellation]}, "
                  f"die stornierte Rechnung {cancelled} in {self.currency_of[cancelled]}.", file=sys.stderr)

    def check_currencies(self, number):
        self.check_cancellation_currency(number)
        for final in self.deducted_in.get(number, []) + self.released_by.get(number, []):
            self.check_cancellation_currency(final)
        for final in self.deducted_in.get(number, []):
            if self.currency_of[final] != self.currency_of[number]:
                print(f"Achtung: {number} steht in {self.currency_of[number]}, wird aber in der "
                      f"Schlussrechnung {final} in {self.currency_of[final]} abgesetzt.", file=sys.stderr)

    def report_cancelled(self, number, cancellation):
        if number in self.deducted_in:
            # Weder offen noch in Ordnung: Eine gültige Schlussrechnung
            # setzt Geld ab, das der Kunde zurückbekommen hat.
            print(f"Achtung: {number} ist durch {cancellation} storniert, wird aber in "
                  f"{final_invoice_phrase(self.deducted_in[number])} abgesetzt.", file=sys.stderr)
        else:
            print(f"{number} ist durch {cancellation} storniert – gilt nicht als offen.",
                  file=sys.stderr)

    def report_deducted(self, number):
        if len(self.deducted_in[number]) > 1:
            # Der Generator lehnt dieselbe Nummer zweimal ab, aber nur
            # innerhalb einer Datei (ADR-0001). Über Dateigrenzen sieht
            # das nur, wer das Verzeichnis liest (#67).
            print(f"Achtung: {number} wird mehrfach abgesetzt – in "
                  f"{final_invoice_phrase(self.deducted_in[number])}.", file=sys.stderr)

    def is_open(self, number) -> bool:
        cancellation = self.cancelled_by.get(number)
        if cancellation:
            self.report_cancelled(number, cancellation)
            return False
        if number in self.deducted_in:
            self.report_deducted(number)
            return False
        if number in self.released_by:
            print(f"{number} war in {final_invoice_phrase(self.released_by[number], 'stornierten ')} "
                  f"abgesetzt – gilt wieder als offen.", file=sys.stderr)
        return True


def read_invoice(file, loader):
    try:
        return yaml.load(file.read_text(encoding="utf-8"), Loader=loader)
    except (yaml.YAMLError, UnicodeDecodeError) as error:
        # Warnen statt still überspringen: Eine kaputte Datei könnte genau
        # die gesuchte Abschlagsrechnung sein. Eine Zeile genügt; die
        # ausführliche Meldung gibt der Generator, wenn man die Datei mit
        # ihm liest.
        mark = getattr(error, "problem_mark", None)
        location = f", Zeile {mark.line + 1}" if mark else ""
        reason = getattr(error, "problem", None) or str(error).splitlines()[0]
        print(f"Übersprungen, nicht lesbar: {file}{location}: {reason}", file=sys.stderr)
        return None


def read_archive(directory) -> Archive:
    archive = Archive()
    # safe_load nähme den Leser in Python, auch wenn libyaml da ist: bei 2000
    # Dateien rund 13 statt 1,6 Sekunden (#565).
    loader = getattr(yaml, "CSafeLoader", yaml.SafeLoader)
    # rglob wie bei naechste-nummer.py: Abschlag und Schlussrechnung liegen
    # oft in verschiedenen Jahrgängen.
    for file in sorted(directory.rglob("*.yaml")):
        archive.add(file, read_invoice(file, loader))
    return archive


def customer_of(invoice) -> str:
    customer = invoice.get("kunde")
    return customer.get("name", "") if isinstance(customer, dict) else ""


def customer_prepayment_invoices(archive, customer, directory) -> list:
    found = [(d, r) for d, r in archive.prepayment_invoices if customer_of(r) == customer]
    if not found:
        # Ein leicht abweichender Name fiele sonst als "nichts offen" durch.
        others = sorted({customer_of(r) for _, r in archive.prepayment_invoices} - {""})
        if others:
            print(f"Keine Abschlagsrechnung an '{customer}'. Abschlagsrechnungen gibt es an: "
                  + "; ".join(others), file=sys.stderr)
        else:
            print(f"Keine Abschlagsrechnung im Verzeichnis {directory}.", file=sys.stderr)
    return found


def main() -> int:
    p = argparse.ArgumentParser()
    # Die Namen der Oberfläche bleiben deutsch, der Skill ruft sie so auf;
    # metavar trennt sie vom Attribut.
    p.add_argument("directory", metavar="verzeichnis", type=pathlib.Path)
    p.add_argument(
        "customer", metavar="kunde", help="Kundenname genau so, wie er unter kunde/name steht"
    )
    args = p.parse_args()

    if not args.directory.is_dir():
        print(f"Verzeichnis nicht gefunden: {args.directory}", file=sys.stderr)
        return 1

    archive = read_archive(args.directory)

    # Erst jetzt, wo alle Dateien gelesen sind: Ein Storno darf in der
    # Verzeichnisreihenfolge hinter seiner Schlussrechnung liegen.
    archive.split_final_invoices()

    customer_invoices = customer_prepayment_invoices(archive, args.customer, args.directory)
    if not customer_invoices:
        return 0

    still_open = []
    for file, invoice in sorted(customer_invoices, key=lambda t: as_text(t[1].get("nummer", ""))):
        number = as_text(invoice.get("nummer", ""))
        # Die Währung vor allem anderen: Sie gilt unabhängig davon, ob der
        # Abschlag danach offen ist.
        archive.check_currencies(number)
        if archive.is_open(number):
            still_open.append((file, invoice))
            print(f"{invoice.get('nummer')}\t{invoice.get('datum')}\t{file}")
    if not still_open:
        # "oder storniert" nur, wenn wirklich eines dabei war – sonst nennt die
        # Meldung einen Grund, den es nicht gibt.
        how = ("abgesetzt oder storniert"
               if any(as_text(r.get("nummer", "")) in archive.cancelled_by for _, r in customer_invoices)
               else "abgesetzt")
        print(f"Alle {len(customer_invoices)} Abschlagsrechnungen an '{args.customer}' sind schon {how}.",
              file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
