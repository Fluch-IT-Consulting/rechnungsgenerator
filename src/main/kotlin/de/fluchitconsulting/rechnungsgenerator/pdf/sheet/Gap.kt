package de.fluchitconsulting.rechnungsgenerator.pdf.sheet

/**
 * Eine Lücke des Pflichtangaben-Netzes (#677). [expected] ist schon gesetzt und keine Liste: Bei Skonto müssen alle
 * Stufen zusammen dastehen, eine Aufzählung mit „oder“ wäre dort falsch.
 */
data class Gap(
    val detail: String,
    val kind: Kind,
    val expected: String,
) {
    fun describe(): String = "$detail: $expected ${kind.phrase}"

    sealed class Kind(
        val phrase: String,
    ) {
        data object Missing : Kind("steht nicht im PDF")

        data object Unexpected : Kind("steht im PDF, gehört aber nicht hinein")

        data class MissingOnPage(
            val page: Int,
        ) : Kind("steht nicht auf Seite $page")

        data class UnexpectedOnPage(
            val page: Int,
        ) : Kind("steht auf Seite $page, gehört aber nicht dorthin")

        data object Incomplete : Kind("steht auf keiner Seite vollständig")

        data object Scattered : Kind("steht nicht zusammen auf einer Seite")
    }
}
