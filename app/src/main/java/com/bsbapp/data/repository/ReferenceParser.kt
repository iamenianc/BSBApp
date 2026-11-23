package com.bsbapp.data.repository

import com.bsbapp.data.bible.BookEntity

data class ParsedReference(
    val book: BookEntity,
    val startChapter: Int,
    val startVerse: Int?,
    val endChapter: Int? = null,
    val endVerse: Int? = null,
) {
    fun formatDisplay(): String {
        val base = "${book.name} $startChapter"
        if (startVerse == null) return base
        val endC = endChapter ?: startChapter
        val endV = endVerse ?: startVerse
        return when {
            endC != startChapter -> "$base:$startVerse–$endC:$endV"
            endV != startVerse -> "$base:$startVerse–$endV"
            else -> "$base:$startVerse"
        }
    }
}

/**
 * Fast (< 1ms) offline passage reference parser supporting compact shorthand
 * such as "1co 13 4", "jn 3:16", "ps 23", "mt 17:21", "song 2:1-4", "jude 24".
 */
object ReferenceParser {

    private val SINGLE_CHAPTER_CODES = setOf("OBA", "PHM", "2JN", "3JN", "JUD")

    private val ALIASES: Map<String, String> = mapOf(
        // OT
        "gn" to "GEN", "gen" to "GEN", "ge" to "GEN", "genesis" to "GEN",
        "ex" to "EXO", "exo" to "EXO", "exod" to "EXO", "exodus" to "EXO",
        "lv" to "LEV", "lev" to "LEV", "le" to "LEV", "leviticus" to "LEV",
        "nm" to "NUM", "nu" to "NUM", "num" to "NUM", "numb" to "NUM", "numbers" to "NUM",
        "dt" to "DEU", "de" to "DEU", "deu" to "DEU", "deut" to "DEU", "deuteronomy" to "DEU",
        "jos" to "JOS", "josh" to "JOS", "joshua" to "JOS",
        "jdg" to "JDG", "judg" to "JDG", "jg" to "JDG", "judges" to "JDG",
        "ru" to "RUT", "rut" to "RUT", "ruth" to "RUT",
        "1sa" to "1SA", "1sam" to "1SA", "1sm" to "1SA", "1samuel" to "1SA",
        "2sa" to "2SA", "2sam" to "2SA", "2sm" to "2SA", "2samuel" to "2SA",
        "1ki" to "1KI", "1kgs" to "1KI", "1kg" to "1KI", "1kn" to "1KI", "1kings" to "1KI",
        "2ki" to "2KI", "2kgs" to "2KI", "2kg" to "2KI", "2kn" to "2KI", "2kings" to "2KI",
        "1ch" to "1CH", "1chr" to "1CH", "1chron" to "1CH", "1chronicles" to "1CH",
        "2ch" to "2CH", "2chr" to "2CH", "2chron" to "2CH", "2chronicles" to "2CH",
        "ezr" to "EZR", "ezra" to "EZR",
        "ne" to "NEH", "neh" to "NEH", "nehemiah" to "NEH",
        "es" to "EST", "est" to "EST", "esth" to "EST", "esther" to "EST",
        "jb" to "JOB", "job" to "JOB",
        "ps" to "PSA", "psa" to "PSA", "psm" to "PSA", "pss" to "PSA", "psalm" to "PSA", "psalms" to "PSA",
        "pr" to "PRO", "pro" to "PRO", "prov" to "PRO", "prv" to "PRO", "proverbs" to "PRO",
        "ec" to "ECC", "ecc" to "ECC", "eccl" to "ECC", "eccles" to "ECC", "ecclesiastes" to "ECC", "qoh" to "ECC",
        "ss" to "SNG", "so" to "SNG", "sng" to "SNG", "song" to "SNG", "sos" to "SNG", "cant" to "SNG", "songofsolomon" to "SNG", "songofsongs" to "SNG",
        "is" to "ISA", "isa" to "ISA", "isaiah" to "ISA",
        "je" to "JER", "jer" to "JER", "jeremiah" to "JER",
        "la" to "LAM", "lam" to "LAM", "lamentations" to "LAM",
        "ez" to "EZK", "eze" to "EZK", "ezk" to "EZK", "ezek" to "EZK", "ezekiel" to "EZK",
        "dn" to "DAN", "da" to "DAN", "dan" to "DAN", "daniel" to "DAN",
        "ho" to "HOS", "hos" to "HOS", "hosea" to "HOS",
        "jl" to "JOL", "joe" to "JOL", "jol" to "JOL", "joel" to "JOL",
        "am" to "AMO", "amo" to "AMO", "amos" to "AMO",
        "ob" to "OBA", "oba" to "OBA", "obad" to "OBA", "obadiah" to "OBA",
        "jon" to "JON", "jnh" to "JON", "jonah" to "JON",
        "mi" to "MIC", "mic" to "MIC", "micah" to "MIC",
        "na" to "NAM", "nah" to "NAM", "nam" to "NAM", "nahum" to "NAM",
        "hb" to "HAB", "hab" to "HAB", "habakkuk" to "HAB",
        "zp" to "ZEP", "zep" to "ZEP", "zeph" to "ZEP", "zephaniah" to "ZEP",
        "hg" to "HAG", "hag" to "HAG", "haggai" to "HAG",
        "zc" to "ZEC", "zec" to "ZEC", "zech" to "ZEC", "zechariah" to "ZEC",
        "ml" to "MAL", "mal" to "MAL", "malachi" to "MAL",
        // NT
        "mt" to "MAT", "mat" to "MAT", "matt" to "MAT", "matthew" to "MAT",
        "mk" to "MRK", "mr" to "MRK", "mrk" to "MRK", "mar" to "MRK", "mark" to "MRK",
        "lk" to "LUK", "lu" to "LUK", "luk" to "LUK", "luke" to "LUK",
        "jn" to "JHN", "joh" to "JHN", "jhn" to "JHN", "john" to "JHN",
        "ac" to "ACT", "act" to "ACT", "acts" to "ACT",
        "rm" to "ROM", "ro" to "ROM", "rom" to "ROM", "romans" to "ROM",
        "1co" to "1CO", "1cor" to "1CO", "1corinthians" to "1CO",
        "2co" to "2CO", "2cor" to "2CO", "2corinthians" to "2CO",
        "ga" to "GAL", "gal" to "GAL", "galatians" to "GAL",
        "ep" to "EPH", "eph" to "EPH", "ephesians" to "EPH",
        "php" to "PHP", "phil" to "PHP", "phl" to "PHP", "philippians" to "PHP",
        "co" to "COL", "col" to "COL", "colossians" to "COL",
        "1th" to "1TH", "1thes" to "1TH", "1thess" to "1TH", "1thessalonians" to "1TH",
        "2th" to "2TH", "2thes" to "2TH", "2thess" to "2TH", "2thessalonians" to "2TH",
        "1ti" to "1TI", "1tim" to "1TI", "1tm" to "1TI", "1timothy" to "1TI",
        "2ti" to "2TI", "2tim" to "2TI", "2tm" to "2TI", "2timothy" to "2TI",
        "ti" to "TIT", "tit" to "TIT", "titus" to "TIT",
        "phm" to "PHM", "phlm" to "PHM", "pm" to "PHM", "philemon" to "PHM",
        "he" to "HEB", "heb" to "HEB", "hebrews" to "HEB",
        "ja" to "JAS", "jas" to "JAS", "jm" to "JAS", "jam" to "JAS", "james" to "JAS",
        "1pe" to "1PE", "1pet" to "1PE", "1pt" to "1PE", "1peter" to "1PE",
        "2pe" to "2PE", "2pet" to "2PE", "2pt" to "2PE", "2peter" to "2PE",
        "1jn" to "1JN", "1jo" to "1JN", "1joh" to "1JN", "1john" to "1JN",
        "2jn" to "2JN", "2jo" to "2JN", "2joh" to "2JN", "2john" to "2JN",
        "3jn" to "3JN", "3jo" to "3JN", "3joh" to "3JN", "3john" to "3JN",
        "jd" to "JUD", "jud" to "JUD", "jude" to "JUD",
        "re" to "REV", "rv" to "REV", "rev" to "REV", "revelation" to "REV", "revelations" to "REV",
    )

    private val REF_REGEX = Regex(
        """^\s*([1-3]?\s*[a-zA-Z][a-zA-Z\s.]*?)\s*(\d+)(?:[:.\s]+(\d+))?(?:\s*[-–—]\s*(?:(\d+):)?(\d+))?\s*$"""
    )

    fun parse(input: String, books: List<BookEntity>): ParsedReference? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val booksByCode = books.associateBy { it.code }

        // Check book-only match first (e.g., "Psalms", "Romans", "1co")
        val normalizedWhole = normalizeBookKey(trimmed)
        if (!trimmed.any { it.isDigit() } || normalizedWhole in ALIASES) {
            val matched = resolveBook(normalizedWhole, books, booksByCode)
            if (matched != null && trimmed.lastOrNull()?.isDigit() != true) {
                return ParsedReference(book = matched, startChapter = 1, startVerse = 1)
            }
        }

        val m = REF_REGEX.matchEntire(trimmed) ?: return null
        val bookPart = normalizeBookKey(m.groupValues[1])
        val book = resolveBook(bookPart, books, booksByCode) ?: return null

        val num1 = m.groupValues[2].toIntOrNull() ?: return null
        val num2 = m.groupValues[3].toIntOrNull()
        val rangeCh = m.groupValues[4].toIntOrNull()
        val rangeEnd = m.groupValues[5].toIntOrNull()

        return if (book.code in SINGLE_CHAPTER_CODES && num2 == null) {
            // e.g., "jude 24" or "phm 1-3" -> Chapter 1, verse num1
            val startV = num1.coerceAtLeast(1)
            val endV = (rangeEnd ?: startV).coerceAtLeast(startV)
            ParsedReference(
                book = book,
                startChapter = 1,
                startVerse = startV,
                endChapter = 1,
                endVerse = endV,
            )
        } else {
            val ch = num1.coerceIn(1, book.chapterCount)
            if (num2 == null) {
                val endCh = rangeEnd?.coerceIn(ch, book.chapterCount) ?: ch
                ParsedReference(book = book, startChapter = ch, startVerse = 1, endChapter = endCh, endVerse = null)
            } else {
                val endCh = (rangeCh ?: ch).coerceIn(ch, book.chapterCount)
                val endV = rangeEnd ?: num2
                ParsedReference(
                    book = book,
                    startChapter = ch,
                    startVerse = num2.coerceAtLeast(1),
                    endChapter = endCh,
                    endVerse = endV.coerceAtLeast(1),
                )
            }
        }
    }

    private fun normalizeBookKey(raw: String): String {
        return raw.lowercase()
            .replace(".", "")
            .replace(Regex("""\s+"""), "")
            .trim()
    }

    private fun resolveBook(
        key: String,
        books: List<BookEntity>,
        booksByCode: Map<String, BookEntity>,
    ): BookEntity? {
        if (key.isEmpty()) return null
        ALIASES[key]?.let { code -> booksByCode[code]?.let { return it } }
        // Prefix match on canonical book name (requires >= 2 chars to avoid accidental search hijack)
        if (key.length >= 2) {
            books.firstOrNull { normalizeBookKey(it.name).startsWith(key) }?.let { return it }
            books.firstOrNull { normalizeBookKey(it.shortName).startsWith(key) }?.let { return it }
        }
        return null
    }
}
