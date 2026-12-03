package de.fluchitconsulting.rechnungsgenerator.core.accepted

import de.fluchitconsulting.rechnungsgenerator.core.calculation.CalculatedInvoice
import de.fluchitconsulting.rechnungsgenerator.core.model.Design
import de.fluchitconsulting.rechnungsgenerator.core.rules.DesignRules
import de.fluchitconsulting.rechnungsgenerator.core.rules.Finding
import de.fluchitconsulting.rechnungsgenerator.core.rules.InvoiceKind
import de.fluchitconsulting.rechnungsgenerator.core.rules.InvoiceKindRules
import de.fluchitconsulting.rechnungsgenerator.core.rules.InvoiceRules
import de.fluchitconsulting.rechnungsgenerator.core.rules.Severity

/**
 * Die einzige Form, die sich setzen lässt (ADR-0007). Die Rechnungsart steht in [kind] und nicht im flachen Modell
 * hinter [calculated] (ADR-0008); das Design in [design] und nicht in den Stammdaten, denn die Rechnung kann ein
 * anderes wählen (#701).
 */
class AcceptedInvoice private constructor(
    val calculated: CalculatedInvoice,
    val kind: InvoiceKind,
    /** Hier nicht mehr `null`: Wer setzt, braucht keinen eigenen Abbruch dafür (#150). */
    val fileBaseName: String,
    /** Die Hinweise. Abbrüche hat eine angenommene Rechnung nicht – dafür steht der Typ. */
    val hints: List<Finding>,
    /** Das Design, in dem sie geprüft ist und gesetzt wird. */
    val design: Design,
) {
    companion object {
        /**
         * Angenommen wird nur ohne Abbruch, mit gebauter Rechnungsart und mit Dateinamen. Geprüft hier und nicht in der
         * [CalculatedInvoice]: Befunde sind ein Urteil und kein abgeleiteter Wert (#105).
         */
        fun check(
            calculated: CalculatedInvoice,
            design: Design,
        ): Verdict =
            when (val content = judge(calculated, DesignRules.check(calculated, design))) {
                is ContentVerdict.Accepted -> {
                    val fileBaseName = calculated.fileBaseName
                    if (fileBaseName == null) {
                        Verdict.Rejected(content.findings)
                    } else {
                        Verdict.Accepted(AcceptedInvoice(calculated, content.kind, fileBaseName, content.findings, design))
                    }
                }
                is ContentVerdict.Rejected -> {
                    Verdict.Rejected(content.findings)
                }
            }

        /**
         * Dieselbe Prüfung ohne Design, für `abschlaege`: Es übernimmt eine schon gestellte Rechnung und setzt nichts.
         * Eine [AcceptedInvoice] entsteht dabei nicht, so kommt zum Satz nur, wer das Design geprüft hat (#701).
         */
        fun checkContent(calculated: CalculatedInvoice): ContentVerdict = judge(calculated, designFindings = emptyList())

        private fun judge(
            calculated: CalculatedInvoice,
            designFindings: List<Finding>,
        ): ContentVerdict {
            val kindCheck = InvoiceKindRules.check(calculated)
            val findings = InvoiceRules.check(calculated, kindCheck, designFindings)
            val hasAbort = findings.any { it.severity == Severity.ABORT }
            return when (kindCheck) {
                is InvoiceKindRules.Result.Built -> {
                    if (hasAbort) ContentVerdict.Rejected(findings) else ContentVerdict.Accepted(calculated, kindCheck.kind, findings)
                }
                is InvoiceKindRules.Result.NotBuilt -> {
                    ContentVerdict.Rejected(findings)
                }
            }
        }
    }
}

sealed interface Verdict {
    /** Alle Befunde der Prüfung, in der Reihenfolge der Regelgruppen (#49). */
    val findings: List<Finding>

    data class Accepted(val invoice: AcceptedInvoice) : Verdict {
        // Die Hinweise hält die angenommene Rechnung selbst.
        override val findings: List<Finding> get() = invoice.hints
    }

    /** Alle Befunde, auch die Hinweise. Was abbricht, steht in [aborts]. */
    data class Rejected(override val findings: List<Finding>) : Verdict {
        val aborts: List<Finding> get() = findings.filter { it.severity == Severity.ABORT }
    }
}

/** Das Urteil von [AcceptedInvoice.checkContent]: ohne Design und ohne Dateinamen, denn gesetzt wird nichts. */
sealed interface ContentVerdict {
    val findings: List<Finding>

    data class Accepted(
        val calculated: CalculatedInvoice,
        val kind: InvoiceKind,
        override val findings: List<Finding>,
    ) : ContentVerdict

    data class Rejected(override val findings: List<Finding>) : ContentVerdict {
        val aborts: List<Finding> get() = findings.filter { it.severity == Severity.ABORT }
    }
}
