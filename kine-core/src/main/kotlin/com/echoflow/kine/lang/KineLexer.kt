package com.echoflow.kine.lang

/** Source location for crisp parser & linter diagnostics. */
data class SourceSpan(val line: Int, val col: Int) {
    override fun toString(): String = "L$line:$col"
}

enum class TokenKind {
    IDENT,
    NUMBER,
    STRING,
    COLOR,
    VAR,       // $name
    ARROW,     // ->
    DOTDOT,    // ..
    LBRACE,    // {
    RBRACE,    // }
    LPAREN,    // (
    RPAREN,    // )
    LBRACKET,  // [
    RBRACKET,  // ]
    COLON,     // :
    COMMA,     // ,
    DOT,       // .
    AT,        // @
    EQUALS,    // =
    PLUS,      // +
    MINUS,     // -
    STAR,      // *
    SLASH,     // /
    PERCENT,   // %
    NEWLINE,
    EOF,
}

data class Token(
    val kind: TokenKind,
    val text: String,
    val unit: String = "",
    val span: SourceSpan,
)

data class KineDiagnostic(
    val severity: Severity,
    val code: String,
    val message: String,
    val span: SourceSpan? = null,
) {
    enum class Severity { ERROR, WARNING, INFO }
}

/**
 * Tokenizer for the KINE motion language.
 *
 * Recognizes unit-suffixed numbers (`0.6s`, `240ms`, `2.5b`, `1bar`, `180deg`, `24f`, `50%`),
 * hex colors (`#RRGGBB`, `#RRGGBBAA`, `#RGB`), `$var` references, `"strings"` with `${expr}`
 * or `$ident` interpolation preserved for the parser/evaluator, `//` and `# ` comments, `->`, `..`.
 */
class KineLexer(private val src: String) {
    private var i = 0
    private var line = 1
    private var col = 1

    fun tokenize(): Pair<List<Token>, List<KineDiagnostic>> {
        val out = ArrayList<Token>(256)
        val diags = ArrayList<KineDiagnostic>()

        while (i < src.length) {
            val c = src[i]
            when {
                c == ' ' || c == '\t' || c == '\r' -> advance()
                c == '\n' || c == ';' -> {
                    val sp = SourceSpan(line, col)
                    val tokText = if (c == ';') ";" else "\n"
                    advance()
                    // Collapse consecutive statement separators
                    if (out.isNotEmpty() && out.last().kind != TokenKind.NEWLINE) {
                        out += Token(TokenKind.NEWLINE, tokText, span = sp)
                    }
                }
                c == '/' && peek(1) == '/' -> {
                    while (i < src.length && src[i] != '\n') advance()
                }
                c == '/' && peek(1) == '*' -> {
                    advance(); advance()
                    while (i < src.length && !(src[i] == '*' && peek(1) == '/')) advance()
                    if (i < src.length) { advance(); advance() }
                }
                c == '#' && isHexColorStart() -> {
                    val sp = SourceSpan(line, col)
                    val start = i
                    advance() // '#'
                    while (i < src.length && src[i].isHexDigit()) advance()
                    out += Token(TokenKind.COLOR, src.substring(start, i), span = sp)
                }
                c == '#' -> {
                    // Treat `# comment` when not followed by valid hex color digits
                    while (i < src.length && src[i] != '\n') advance()
                }
                c == '"' || c == '\'' -> {
                    val sp = SourceSpan(line, col)
                    val quote = c
                    advance()
                    val sb = StringBuilder()
                    var closed = false
                    while (i < src.length) {
                        val ch = src[i]
                        if (ch == '\\' && i + 1 < src.length) {
                            advance()
                            when (val esc = src[i]) {
                                'n' -> sb.append('\n')
                                't' -> sb.append('\t')
                                '"' -> sb.append('"')
                                '\'' -> sb.append('\'')
                                '\\' -> sb.append('\\')
                                else -> sb.append(esc)
                            }
                            advance()
                        } else if (ch == quote) {
                            advance()
                            closed = true
                            break
                        } else {
                            sb.append(ch)
                            advance()
                        }
                    }
                    if (!closed) {
                        diags += KineDiagnostic(KineDiagnostic.Severity.ERROR, "unterminated_string", "Unterminated string literal", sp)
                    }
                    out += Token(TokenKind.STRING, sb.toString(), span = sp)
                }
                c == '$' -> {
                    val sp = SourceSpan(line, col)
                    advance()
                    val start = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_')) advance()
                    out += Token(TokenKind.VAR, src.substring(start, i), span = sp)
                }
                c.isDigit() -> {
                    val sp = SourceSpan(line, col)
                    val numStart = i
                    while (i < src.length && src[i].isDigit()) advance()
                    if (i < src.length && src[i] == '.' && peek(1)?.isDigit() == true) {
                        advance()
                        while (i < src.length && src[i].isDigit()) advance()
                    }
                    val numText = src.substring(numStart, i)
                    val unitStart = i
                    if (i < src.length && src[i] == '%') {
                        advance()
                    } else {
                        while (i < src.length && src[i].isLetter()) advance()
                    }
                    val unit = src.substring(unitStart, i).lowercase()
                    out += Token(TokenKind.NUMBER, numText, unit = unit, span = sp)
                }
                c.isLetter() || c == '_' -> {
                    val sp = SourceSpan(line, col)
                    val start = i
                    while (i < src.length && (src[i].isLetterOrDigit() || src[i] == '_' || src[i] == '-')) {
                        // Do not consume '-' when it's `->` or binary subtraction without adjacent ident
                        if (src[i] == '-' && (peek(1) == '>' || peek(1)?.isLetter() != true)) break
                        advance()
                    }
                    out += Token(TokenKind.IDENT, src.substring(start, i), span = sp)
                }
                c == '-' && peek(1) == '>' -> {
                    val sp = SourceSpan(line, col)
                    advance(); advance()
                    out += Token(TokenKind.ARROW, "->", span = sp)
                }
                c == '.' && peek(1) == '.' -> {
                    val sp = SourceSpan(line, col)
                    advance(); advance()
                    out += Token(TokenKind.DOTDOT, "..", span = sp)
                }
                else -> {
                    val sp = SourceSpan(line, col)
                    val kind = when (c) {
                        '{' -> TokenKind.LBRACE
                        '}' -> TokenKind.RBRACE
                        '(' -> TokenKind.LPAREN
                        ')' -> TokenKind.RPAREN
                        '[' -> TokenKind.LBRACKET
                        ']' -> TokenKind.RBRACKET
                        ':' -> TokenKind.COLON
                        ',' -> TokenKind.COMMA
                        '.' -> TokenKind.DOT
                        '@' -> TokenKind.AT
                        '=' -> TokenKind.EQUALS
                        '+' -> TokenKind.PLUS
                        '-' -> TokenKind.MINUS
                        '*' -> TokenKind.STAR
                        '/' -> TokenKind.SLASH
                        '%' -> TokenKind.PERCENT
                        else -> null
                    }
                    advance()
                    if (kind != null) {
                        out += Token(kind, c.toString(), span = sp)
                    } else {
                        diags += KineDiagnostic(KineDiagnostic.Severity.WARNING, "unexpected_char", "Ignoring unexpected character '$c'", sp)
                    }
                }
            }
        }
        out += Token(TokenKind.EOF, "", span = SourceSpan(line, col))
        return out to diags
    }

    private fun peek(offset: Int): Char? = if (i + offset < src.length) src[i + offset] else null

    private fun advance() {
        if (i < src.length) {
            if (src[i] == '\n') {
                line++
                col = 1
            } else {
                col++
            }
            i++
        }
    }

    private fun isHexColorStart(): Boolean {
        var k = 1
        while (i + k < src.length && src[i + k].isHexDigit()) k++
        val digits = k - 1
        val after = peek(k)
        val boundary = after == null || (!after.isLetterOrDigit() && after != '_')
        return boundary && (digits == 3 || digits == 4 || digits == 6 || digits == 8)
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
}
