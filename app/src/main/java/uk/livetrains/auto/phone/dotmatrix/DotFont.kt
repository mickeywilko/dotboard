package uk.livetrains.auto.phone.dotmatrix

/**
 * A small proportional dot-matrix font in the style of UK station departure boards.
 * Original glyph designs. Each glyph is up to 9 rows: rows 0–6 sit on the baseline
 * (capitals are 7 dots tall, lower case 5), rows 7–8 hold descenders.
 *
 * Pure Kotlin, so layout is unit tested without Android.
 */
object DotFont {
    const val GLYPH_ROWS = 9
    /** Rows per text line: glyph rows plus one row of spacing. */
    const val LINE_ROWS = 10
    const val LETTER_SPACING = 1
    private const val SPACE_WIDTH = 3

    /** Raw glyph specs, row strings top to bottom. Exposed for tests. */
    internal val RAW: List<Pair<Char, String>> = listOf(
        // Capitals
        'A' to "01110 10001 10001 11111 10001 10001 10001",
        'B' to "11110 10001 10001 11110 10001 10001 11110",
        'C' to "01110 10001 10000 10000 10000 10001 01110",
        'D' to "11110 10001 10001 10001 10001 10001 11110",
        'E' to "11111 10000 10000 11110 10000 10000 11111",
        'F' to "11111 10000 10000 11110 10000 10000 10000",
        'G' to "01110 10001 10000 10111 10001 10001 01111",
        'H' to "10001 10001 10001 11111 10001 10001 10001",
        'I' to "111 010 010 010 010 010 111",
        'J' to "00111 00010 00010 00010 00010 10010 01100",
        'K' to "10001 10010 10100 11000 10100 10010 10001",
        'L' to "10000 10000 10000 10000 10000 10000 11111",
        'M' to "10001 11011 10101 10101 10001 10001 10001",
        'N' to "10001 10001 11001 10101 10011 10001 10001",
        'O' to "01110 10001 10001 10001 10001 10001 01110",
        'P' to "11110 10001 10001 11110 10000 10000 10000",
        'Q' to "01110 10001 10001 10001 10101 10010 01101",
        'R' to "11110 10001 10001 11110 10100 10010 10001",
        'S' to "01111 10000 10000 01110 00001 00001 11110",
        'T' to "11111 00100 00100 00100 00100 00100 00100",
        'U' to "10001 10001 10001 10001 10001 10001 01110",
        'V' to "10001 10001 10001 10001 10001 01010 00100",
        'W' to "10001 10001 10001 10101 10101 10101 01010",
        'X' to "10001 10001 01010 00100 01010 10001 10001",
        'Y' to "10001 10001 01010 00100 00100 00100 00100",
        'Z' to "11111 00001 00010 00100 01000 10000 11111",
        // Lower case (x-height rows 2–6, descenders rows 7–8)
        'a' to "0000 0000 0110 0001 0111 1001 0111",
        'b' to "1000 1000 1110 1001 1001 1001 1110",
        'c' to "0000 0000 0111 1000 1000 1000 0111",
        'd' to "0001 0001 0111 1001 1001 1001 0111",
        'e' to "0000 0000 0110 1001 1111 1000 0111",
        'f' to "001 010 010 111 010 010 010",
        'g' to "0000 0000 0111 1001 1001 1001 0111 0001 0110",
        'h' to "1000 1000 1110 1001 1001 1001 1001",
        'i' to "1 0 1 1 1 1 1",
        'j' to "01 00 01 01 01 01 01 01 10",
        'k' to "1000 1000 1001 1010 1100 1010 1001",
        'l' to "1 1 1 1 1 1 1",
        'm' to "00000 00000 11010 10101 10101 10101 10101",
        'n' to "0000 0000 1110 1001 1001 1001 1001",
        'o' to "0000 0000 0110 1001 1001 1001 0110",
        'p' to "0000 0000 1110 1001 1001 1001 1110 1000 1000",
        'q' to "0000 0000 0111 1001 1001 1001 0111 0001 0001",
        'r' to "000 000 101 110 100 100 100",
        's' to "0000 0000 0111 1000 0110 0001 1110",
        't' to "010 010 111 010 010 010 001",
        'u' to "0000 0000 1001 1001 1001 1001 0111",
        'v' to "00000 00000 10001 10001 10001 01010 00100",
        'w' to "00000 00000 10001 10001 10101 10101 01010",
        'x' to "0000 0000 1001 1001 0110 1001 1001",
        'y' to "0000 0000 1001 1001 1001 1001 0111 0001 0110",
        'z' to "0000 0000 1111 0001 0110 1000 1111",
        // Digits (all 5 wide so times line up)
        '0' to "01110 10001 10011 10101 11001 10001 01110",
        '1' to "00100 01100 00100 00100 00100 00100 01110",
        '2' to "01110 10001 00001 00010 00100 01000 11111",
        '3' to "11111 00010 00100 00010 00001 10001 01110",
        '4' to "00010 00110 01010 10010 11111 00010 00010",
        '5' to "11111 10000 11110 00001 00001 10001 01110",
        '6' to "00110 01000 10000 11110 10001 10001 01110",
        '7' to "11111 00001 00010 00100 01000 01000 01000",
        '8' to "01110 10001 10001 01110 10001 10001 01110",
        '9' to "01110 10001 10001 01111 00001 00010 01100",
        // Punctuation and symbols
        ':' to "0 1 1 0 1 1 0",
        '.' to "0 0 0 0 0 0 1",
        ',' to "00 00 00 00 00 01 01 10",
        ';' to "00 01 01 00 00 01 01 10",
        '\'' to "1 1 0 0 0 0 0",
        '"' to "101 101 000 000 000 000 000",
        '!' to "1 1 1 1 1 0 1",
        '?' to "01110 10001 00001 00010 00100 00000 00100",
        '-' to "000 000 000 111 000 000 000",
        '+' to "00000 00100 00100 11111 00100 00100 00000",
        '=' to "0000 0000 1111 0000 1111 0000 0000",
        '/' to "00001 00010 00010 00100 01000 01000 10000",
        '(' to "001 010 100 100 100 010 001",
        ')' to "100 010 001 001 001 010 100",
        '[' to "11 10 10 10 10 10 11",
        ']' to "11 01 01 01 01 01 11",
        '&' to "01100 10010 10100 01000 10101 10010 01101",
        '%' to "11001 11010 00010 00100 01000 01011 10011",
        '#' to "01010 01010 11111 01010 11111 01010 01010",
        '@' to "01110 10001 10111 10101 10111 10000 01110",
        '_' to "0000 0000 0000 0000 0000 0000 0000 1111",
        '·' to "0 0 0 1 0 0 0",
        '…' to "00000 00000 00000 00000 00000 00000 10101",
        '★' to "00100 00100 11111 01110 01110 11011 00000",
        '✕' to "00000 10001 01010 00100 01010 10001 00000",
        '>' to "000 100 010 001 010 100 000",
        '<' to "000 001 010 100 010 001 000",
    )

    class Glyph(val width: Int, private val bits: Array<BooleanArray>) {
        fun isLit(col: Int, row: Int): Boolean = bits[row][col]
    }

    private val glyphs: Map<Char, Glyph> = buildMap {
        RAW.forEach { (c, spec) -> put(c, parse(spec)) }
        put(' ', Glyph(SPACE_WIDTH, Array(GLYPH_ROWS) { BooleanArray(SPACE_WIDTH) }))
    }

    private val fallback: Glyph = parse("11111 10001 10001 10001 10001 10001 11111")

    fun glyph(c: Char): Glyph = glyphs[c] ?: glyphs[c.mapLookalike()] ?: fallback

    fun hasGlyph(c: Char): Boolean = c in glyphs

    /** Width of [text] in dots, including the spacing between glyphs. */
    fun width(text: String): Int =
        if (text.isEmpty()) 0 else text.sumOf { glyph(it).width } + LETTER_SPACING * (text.length - 1)

    /** [text] shortened with "…" so it fits in [maxWidth] dots. */
    fun ellipsize(text: String, maxWidth: Int): String {
        if (width(text) <= maxWidth) return text
        var cut = text
        while (cut.isNotEmpty() && width(cut.trimEnd() + "…") > maxWidth) cut = cut.dropLast(1)
        return if (cut.isBlank()) "" else cut.trimEnd() + "…"
    }

    /**
     * Calls [lit] for each lit dot when [text] is drawn with its left edge at column [x]
     * (row 0 = top of the line). Dots outside [clipStart, clipEnd) are skipped.
     */
    inline fun rasterize(
        text: String,
        x: Int,
        clipStart: Int = Int.MIN_VALUE,
        clipEnd: Int = Int.MAX_VALUE,
        lit: (col: Int, row: Int) -> Unit,
    ) {
        var cx = x
        for (c in text) {
            val g = glyph(c)
            if (cx + g.width > clipStart && cx < clipEnd) {
                for (row in 0 until GLYPH_ROWS) for (col in 0 until g.width) {
                    val px = cx + col
                    if (px in clipStart until clipEnd && g.isLit(col, row)) lit(px, row)
                }
            }
            cx += g.width + LETTER_SPACING
        }
    }

    private fun Char.mapLookalike(): Char = when (this) {
        '’', '‘', '`' -> '\''
        '“', '”' -> '"'
        '–', '—' -> '-'
        '×' -> '✕'
        else -> if (isLowerCase() && uppercaseChar() in glyphs) this else this.uppercaseChar()
    }

    private fun parse(spec: String): Glyph {
        val rows = spec.trim().split(Regex("\\s+"))
        require(rows.size <= GLYPH_ROWS) { "too many rows: $spec" }
        val width = rows.first().length
        require(rows.all { it.length == width }) { "ragged glyph: $spec" }
        val bits = Array(GLYPH_ROWS) { r -> BooleanArray(width) { c -> rows.getOrNull(r)?.get(c) == '1' } }
        return Glyph(width, bits)
    }

}
