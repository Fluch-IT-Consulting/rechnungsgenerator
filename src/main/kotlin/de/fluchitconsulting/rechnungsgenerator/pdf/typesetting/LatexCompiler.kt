package de.fluchitconsulting.rechnungsgenerator.pdf.typesetting

import de.fluchitconsulting.rechnungsgenerator.toolchain.ToolchainException
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.LuaLatex
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.LuaLatex.Companion.PROGRAM
import de.fluchitconsulting.rechnungsgenerator.toolchain.process.ToolTimeoutException
import java.io.IOException
import java.nio.file.Path
import java.security.MessageDigest
import java.time.ZoneOffset
import java.util.HexFormat
import kotlin.io.path.exists
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/**
 * [overflowHint]: Was über den Rand seiner Zeile oder Spalte steht; [rerunHint]: Der letzte Lauf verlangte noch einen.
 * Das PDF ist in beiden Fällen vollständig (#480, #493).
 */
data class CompiledPdf(val pdf: Path, val overflowHint: String?, val rerunHint: String?)

/** Setzt eine .tex mit LuaLaTeX zu einem PDF/A. Die .xmpdata trägt denselben Namen, daraus baut pdfx das XMP. */
class LatexCompiler(private val luaLatex: LuaLatex) {
    fun checkAvailable() = luaLatex.checkAvailable()

    fun compile(
        workingDir: Path,
        jobName: String,
        sources: PdfSources,
    ): CompiledPdf {
        requirePlainFileNames(jobName, sources)
        writeSources(workingDir, jobName, sources)
        val last = typeset(workingDir, jobName, sources)
        // Gefragt wird das Protokoll des letzten Laufs: Aus ihm stammt das PDF.
        last.overflowReport()?.let { throw DroppedContentException(it) }
        last.missingCharactersReport()?.let { throw DroppedContentException(it) }
        return CompiledPdf(pdfOrFail(workingDir, jobName), last.overflowHint(), rerunHint(last.log))
    }

    private fun typeset(
        workingDir: Path,
        jobName: String,
        sources: PdfSources,
    ): Pass {
        val id = trailerId(sources)
        val creationDate = sources.creationDate.atStartOfDay(ZoneOffset.UTC).toInstant()

        var log: String
        var passes = 0
        do {
            val run =
                try {
                    luaLatex.run(workingDir, jobName, id, creationDate)
                } catch (e: ToolTimeoutException) {
                    // Ein Satzfehler: Die Eingaben sind maskiert, hängen kann am ehesten ein Logo (#507).
                    throw LatexFailedException(e.message!!, e)
                }
            log = run.log
            if (run.failed) throw LatexFailedException(Pass(jobName, log).errorReport())
            passes++
        } while (needsAnotherPass(log) && passes < MAX_PASSES)
        return Pass(jobName, log)
    }

    private fun requirePlainFileNames(
        jobName: String,
        sources: PdfSources,
    ) {
        // "." und ".." sind für Path schlichte Namen, meinen aber Verzeichnisse.
        sources.files.keys.forEach { name ->
            require(name.isNotBlank() && name != "." && name != "..") { "Kein Dateiname: '$name'" }
            require(name == Path.of(name).fileName.toString()) { "Kein schlichter Dateiname: $name" }
            require(name != "$jobName.tex" && name != "$jobName.xmpdata") { "$name ist schon vergeben" }
        }
    }

    // Scheitert das Schreiben im Temp-Verzeichnis, ist das ein Fehler des Werkzeugs, nicht der Rechnung (#300).
    private fun writeSources(
        workingDir: Path,
        jobName: String,
        sources: PdfSources,
    ) {
        try {
            workingDir.resolve("$jobName.tex").writeText(sources.tex)
            workingDir.resolve("$jobName.xmpdata").writeText(sources.xmpMetadata)
            sources.files.forEach { (name, content) -> workingDir.resolve(name).writeBytes(content) }
        } catch (e: IOException) {
            throw ToolchainException("Die Quellen für $PROGRAM ließen sich nicht nach $workingDir schreiben: ${e.message}", e)
        }
    }

    /**
     * Aus den Quellen statt, wie LuaTeX von sich aus, aus dem Pfad des Temp-Verzeichnisses. Die Null trennt die
     * Quellen („ab“ + „c“ ist nicht „a“ + „bc“), bei Bytes die Länge, weil dort die Null selbst vorkommt. Die
     * Dateien gehen mit ein, sonst änderte ein Logo das PDF, aber nicht die ID (#198). Ebenso das XML der E-Rechnung,
     * unter dem leeren Namen, den keine Datei tragen darf (#499).
     */
    private fun trailerId(sources: PdfSources): String {
        val md5 = MessageDigest.getInstance("MD5")
        md5.update(sources.tex.toByteArray())
        md5.update(0.toByte())
        md5.update(sources.xmpMetadata.toByteArray())
        sources.files.toSortedMap().forEach { (name, content) -> md5.updateEntry(name, content) }
        sources.einvoice?.let { md5.updateEntry("", it) }
        return HexFormat.of().withUpperCase().formatHex(md5.digest())
    }

    private fun MessageDigest.updateEntry(
        name: String,
        content: ByteArray,
    ) {
        update(0.toByte())
        update(name.toByteArray())
        update(0.toByte())
        update(content.size.toString().toByteArray())
        update(0.toByte())
        update(content)
    }

    /**
     * Nicht jedes Paket sagt es gleich: lastpage „Rerun to get“, longtable „Rerun LaTeX“. Fehlte eine Wendung,
     * fiele das erst auf, wenn kein anderes Paket den Lauf mehr verlangt – dann entstünde das PDF aus dem ersten (#321).
     */
    private fun needsAnotherPass(log: String): Boolean = log.lineSequence().any(::requestsRerun)

    private fun requestsRerun(line: String): Boolean =
        line.contains("Rerun to get") || line.contains("Please rerun") || line.contains("Rerun LaTeX")

    /**
     * Ein Hinweis und kein Abbruch (#493): Der Inhalt steht im PDF, doch Spaltenbreiten und Seitenzahlen sind
     * womöglich die eines früheren Laufs (#321).
     */
    private fun rerunHint(log: String): String? {
        val lines = log.lines().filter(::requestsRerun).distinct()
        if (lines.isEmpty()) return null
        return "$PROGRAM verlangte nach $MAX_PASSES Läufen noch einen weiteren. Spaltenbreiten oder Seitenzahlen im PDF " +
            "stimmen womöglich nicht; vor dem Versand das PDF ansehen. $PROGRAM meldet:\n\n${lines.joinToString("\n")}"
    }

    private class Pass(val jobName: String, val log: String) {
        /**
         * Bei `Overfull \vbox` schneidet LuaLaTeX mit Exitcode 0 ab, was übersteht – ein gültiges PDF/A ohne den Inhalt
         * (ADR-0040). `Overfull \hbox` ragt nur über den Rand, das meldet [overflowHint].
         */
        fun overflowReport(): String? {
            val lines = log.lines().filter { it.startsWith("Overfull \\vbox") }.distinct()
            if (lines.isEmpty()) return null
            return "$PROGRAM hat $jobName.tex gesetzt, aber auf einer Seite steht mehr, als das Blatt fasst. " +
                "Was übersteht, fehlte im PDF:\n\n${lines.joinToString("\n")}"
        }

        /**
         * Ein Zeichen, das die Schrift nicht hat, lässt LuaLaTeX mit Exitcode 0 weg – womöglich aus einer Pflichtangabe
         * (#487, ADR-0040). Das Protokoll bricht die Meldung nach 79 Zeichen um, auch mitten im Namen der Schrift.
         */
        fun missingCharactersReport(): String? {
            val byFont =
                MISSING_CHARACTER
                    .findAll(log)
                    .map { match ->
                        val (character, codePoint, font) = match.destructured
                        val fontName = font.replace("\n", "").removePrefix("\"name:").substringBefore(":")
                        fontName to "$character (U+$codePoint)"
                    }.distinct()
                    .groupBy({ it.first }, { it.second })
            if (byFont.isEmpty()) return null
            return "$PROGRAM hat $jobName.tex gesetzt, aber die Schrift hat nicht jedes Zeichen der Rechnung. " +
                "Diese Zeichen fehlten im PDF:\n\n" +
                byFont.entries.joinToString("\n") { (font, characters) -> "  $font: ${characters.joinToString(", ")}" } +
                "\n\nDie Zeichen in Rechnungsdatei oder Stammdaten ersetzen oder ein Design wählen, dessen Schrift sie hat."
        }

        /**
         * Ein Hinweis und kein Abbruch (#480): Was übersteht, ist im PDF, in einer Tabelle aber womöglich über der Spalte
         * daneben. Die Folgezeile nennt den Text, der übersteht.
         */
        fun overflowHint(): String? {
            val lines = log.lines()
            val found =
                lines
                    .withIndex()
                    .filter { (_, line) -> line.startsWith("Overfull \\hbox") }
                    .map { (index, line) -> line + lines.getOrNull(index + 1)?.let { "\n  ${it.trim()}" }.orEmpty() }
                    .distinct()
            if (found.isEmpty()) return null
            return "In $jobName.tex steht etwas über den Rand seiner Zeile oder Spalte hinaus, in einer Tabelle womöglich " +
                "über der Spalte daneben. Vor dem Versand das PDF ansehen. $PROGRAM meldet:\n\n${found.joinToString("\n")}"
        }

        /** Die Zeilen ab „!“ samt zwei Folgezeilen mit der Fundstelle; ohne „!“ der Schluss des Protokolls. */
        fun errorReport(): String {
            val lines = log.lines()
            val relevant =
                lines
                    .withIndex()
                    .filter { (_, line) -> line.startsWith("!") }
                    .flatMap { (index, _) -> lines.subList(index, minOf(index + 3, lines.size)) }
                    .distinct()
            val details = if (relevant.isEmpty()) log.takeLast(800) else relevant.joinToString("\n")
            return "$PROGRAM konnte $jobName.tex nicht übersetzen:\n\n$details"
        }
    }

    private companion object {
        // Obergrenze, nicht Anzahl: Wer nach drei Läufen noch einen will, konvergiert nicht.
        private const val MAX_PASSES = 3

        private val MISSING_CHARACTER = Regex("""Missing character: There is no (.+?) \(U\+([0-9A-F]+)\) in font ([^!]*)!""")
    }

    private fun pdfOrFail(workingDir: Path, jobName: String): Path =
        workingDir.resolve("$jobName.pdf").also {
            if (!it.exists()) throw ToolchainException("$PROGRAM meldete Erfolg, hat aber kein PDF geschrieben: $it")
        }
}

/**
 * Der Satz ist an den Quellen gescheitert. Nur hier kann das Logo schuld sein, nicht an Prüfer, XML oder
 * Einbetten; deshalb nennt `erzeuge` es allein bei diesem Typ (#491, #507).
 */
sealed class TypesettingException(message: String, cause: Throwable? = null) : ToolchainException(message, cause)

/** LuaLaTeX brach ab oder hing. Das trifft meist jedes Blatt eines Designs; `design pruefen` hört dann auf (#697). */
class LatexFailedException(message: String, cause: Throwable? = null) : TypesettingException(message, cause)

/** LuaLaTeX hat gesetzt, aber was übersteht oder der Schrift fehlt, fehlt im PDF (ADR-0040). Hängt oft an einem Blatt. */
class DroppedContentException(message: String) : TypesettingException(message)
