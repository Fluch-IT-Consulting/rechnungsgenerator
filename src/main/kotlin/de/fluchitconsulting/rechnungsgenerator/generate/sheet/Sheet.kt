package de.fluchitconsulting.rechnungsgenerator.generate.sheet

import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import java.io.IOException
import java.nio.file.Path

/**
 * Das gesetzte Blatt, zurückgelesen: der Text je Seite, wie PDFBox ihn in der Reihenfolge des Inhalts liest (#623).
 * Geprüft wird, ob eine Angabe dasteht, nicht wie sie umbricht; deshalb zählt jeder Leerraum als ein Leerzeichen.
 */
class Sheet(
    pageTexts: List<String>,
) {
    /** Je Seite die Zeilen, wie sie dastehen; für eine Prüfung, die doch auf Zeilen achtet. */
    val lines: List<List<String>> = pageTexts.map { page -> page.lines().map(::normalize).filter { it.isNotEmpty() } }

    private val pageTexts = pageTexts.map(::normalize)

    val text: String = this.pageTexts.joinToString(" ")

    val pages: Int get() = pageTexts.size

    fun pageText(page: Int): String = pageTexts[page - 1]

    /** Ob eine der Schreibweisen im Text steht. */
    fun contains(vararg spellings: String): Boolean = spellings.any { normalize(it) in text }

    fun pagesWith(vararg spellings: String): Set<Int> =
        (1..pages).filter { page -> spellings.any { normalize(it) in pageText(page) } }.toSet()

    fun pageWith(spelling: String): Int? = pagesWith(spelling).minOrNull()

    companion object {
        // \s kennt weder U+00A0 noch die schmalen Leerzeichen. Das Minuszeichen
        // nicht mit "-" gleichsetzen, sonst ginge ein Bindestrich durch (#320).
        private val WHITESPACE = Regex("[\\s\\u00A0\\u2009\\u202F]+")

        fun normalize(s: String): String = s.replace(WHITESPACE, " ").trim()

        /** Das PDF hat dieses Programm eben geschrieben; ist es nicht zu lesen, liegt es am Werkzeug, nicht an der Rechnung. */
        fun read(pdf: Path): Sheet =
            try {
                Loader.loadPDF(pdf.toFile()).use { document ->
                    val stripper = PDFTextStripper()
                    Sheet(
                        (1..document.numberOfPages).map { page ->
                            stripper.startPage = page
                            stripper.endPage = page
                            stripper.getText(document)
                        },
                    )
                }
            } catch (e: IOException) {
                throw ToolchainException("Den Text von $pdf konnte PDFBox nicht lesen: ${e.message}", e)
            }
    }
}
