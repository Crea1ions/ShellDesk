package com.example.domain

enum class SyntaxKind { KEYWORD, STRING, COMMENT, NUMBER }

data class SyntaxSpan(val start: Int, val end: Int, val kind: SyntaxKind)

enum class CodeLanguage(val keywords: Set<String>, val lineComment: String?, val blockComment: Boolean, val tripleQuotes: Boolean) {
    KOTLIN(
        setOf(
            "fun", "val", "var", "class", "object", "interface", "enum", "data", "sealed", "if", "else", "when", "for", "while", "do",
            "return", "break", "continue", "in", "is", "as", "import", "package", "private", "public", "protected", "internal",
            "override", "open", "abstract", "suspend", "companion", "init", "this", "super", "null", "true", "false", "try", "catch",
            "finally", "throw", "typealias", "const", "lateinit", "by", "inline", "operator"
        ),
        "//", true, true
    ),
    JAVA(
        setOf(
            "class", "interface", "enum", "extends", "implements", "public", "private", "protected", "static", "final", "abstract",
            "void", "int", "long", "double", "float", "boolean", "char", "byte", "short", "if", "else", "for", "while", "do", "switch",
            "case", "default", "return", "break", "continue", "new", "this", "super", "null", "true", "false", "try", "catch",
            "finally", "throw", "throws", "import", "package", "instanceof"
        ),
        "//", true, true
    ),
    JAVASCRIPT(
        setOf(
            "function", "const", "let", "var", "class", "extends", "if", "else", "for", "while", "do", "switch", "case", "default",
            "return", "break", "continue", "new", "this", "super", "null", "undefined", "true", "false", "try", "catch", "finally",
            "throw", "import", "export", "from", "async", "await", "typeof", "instanceof", "interface", "type", "enum", "implements"
        ),
        "//", true, false
    ),
    C_FAMILY(
        setOf(
            "if", "else", "for", "while", "do", "switch", "case", "default", "return", "break", "continue", "struct", "union", "enum",
            "typedef", "static", "const", "void", "int", "long", "double", "float", "char", "short", "unsigned", "signed", "sizeof",
            "class", "public", "private", "protected", "namespace", "using", "template", "typename", "new", "delete", "nullptr",
            "true", "false", "include", "define", "bool", "auto", "inline", "virtual", "override"
        ),
        "//", true, false
    ),
    RUST(
        setOf(
            "fn", "let", "mut", "const", "static", "struct", "enum", "impl", "trait", "pub", "use", "mod", "crate", "self", "Self",
            "if", "else", "match", "for", "while", "loop", "return", "break", "continue", "in", "as", "ref", "move", "async", "await",
            "true", "false", "where", "type", "unsafe", "dyn"
        ),
        "//", true, false
    ),
    GO(
        setOf(
            "func", "var", "const", "type", "struct", "interface", "map", "chan", "package", "import", "if", "else", "for", "range",
            "switch", "case", "default", "return", "break", "continue", "go", "defer", "select", "nil", "true", "false"
        ),
        "//", true, false
    ),
    PYTHON(
        setOf(
            "def", "class", "if", "elif", "else", "for", "while", "return", "break", "continue", "pass", "import", "from", "as", "with",
            "try", "except", "finally", "raise", "lambda", "yield", "in", "is", "not", "and", "or", "None", "True", "False", "global",
            "nonlocal", "async", "await", "assert", "del"
        ),
        "#", false, true
    ),
    SHELL(
        setOf(
            "if", "then", "else", "elif", "fi", "for", "while", "until", "do", "done", "case", "esac", "in", "function", "return",
            "exit", "local", "export", "echo", "cd", "source", "set", "unset", "read", "shift", "true", "false"
        ),
        "#", false, false
    ),
    JSON(setOf("true", "false", "null"), null, false, false),
    CONFIG(setOf("true", "false", "null", "yes", "no", "on", "off"), "#", false, false);

    companion object {
        /** Resolves the language from a file name; null means no highlighting (plain text, markdown, unknown...). */
        fun forFileName(fileName: String): CodeLanguage? = when (fileName.substringAfterLast('.', "").lowercase()) {
            "kt", "kts" -> KOTLIN
            "java" -> JAVA
            "js", "mjs", "ts", "tsx", "jsx" -> JAVASCRIPT
            "c", "h", "cpp", "cc", "hpp", "cs" -> C_FAMILY
            "rs" -> RUST
            "go" -> GO
            "py" -> PYTHON
            "sh", "bash", "zsh" -> SHELL
            "json" -> JSON
            "toml", "yaml", "yml", "conf", "ini", "properties" -> CONFIG
            else -> null
        }
    }
}

/** Lightweight single-pass tokenizer for code highlighting. It never fails: unknown input stays unstyled. */
object SyntaxHighlighter {
    /** Above this size the editor stays plain to keep typing responsive. */
    const val MAX_HIGHLIGHT_CHARS = 150_000

    fun highlight(text: String, language: CodeLanguage?): List<SyntaxSpan> {
        if (language == null || text.isEmpty() || text.length > MAX_HIGHLIGHT_CHARS) return emptyList()
        val spans = ArrayList<SyntaxSpan>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            when {
                language.lineComment != null && text.startsWith(language.lineComment, i) &&
                    (language.lineComment != "#" || i == 0 || text[i - 1].isWhitespace()) -> {
                    val end = lineEnd(text, i)
                    spans += SyntaxSpan(i, end, SyntaxKind.COMMENT)
                    i = end
                }
                language.blockComment && text.startsWith("/*", i) -> {
                    val close = text.indexOf("*/", i + 2)
                    val end = if (close < 0) n else close + 2
                    spans += SyntaxSpan(i, end, SyntaxKind.COMMENT)
                    i = end
                }
                c == '"' || c == '\'' || (c == '`' && language == CodeLanguage.JAVASCRIPT) -> {
                    val end = stringEnd(text, i, language)
                    if (end > i) {
                        spans += SyntaxSpan(i, end, SyntaxKind.STRING)
                        i = end
                    } else {
                        i++
                    }
                }
                c.isDigit() && (i == 0 || !text[i - 1].isLetterOrDigit() && text[i - 1] != '_') -> {
                    var end = i + 1
                    while (end < n && (text[end].isLetterOrDigit() || text[end] == '.' || text[end] == '_')) end++
                    spans += SyntaxSpan(i, end, SyntaxKind.NUMBER)
                    i = end
                }
                c.isLetter() || c == '_' -> {
                    var end = i + 1
                    while (end < n && (text[end].isLetterOrDigit() || text[end] == '_')) end++
                    if (text.substring(i, end) in language.keywords) spans += SyntaxSpan(i, end, SyntaxKind.KEYWORD)
                    i = end
                }
                else -> i++
            }
        }
        return spans
    }

    private fun lineEnd(text: String, from: Int): Int {
        val nl = text.indexOf('\n', from)
        return if (nl < 0) text.length else nl
    }

    /** Returns the exclusive end of the string literal starting at [start], or [start] when it is not a literal. */
    private fun stringEnd(text: String, start: Int, language: CodeLanguage): Int {
        val quote = text[start]
        val n = text.length
        if (language.tripleQuotes && quote != '`' && text.startsWith("$quote$quote$quote", start)) {
            val close = text.indexOf("$quote$quote$quote", start + 3)
            return if (close < 0) n else close + 3
        }
        // In C-like languages a single quote is a char literal ('x', '\n') or a Rust lifetime ('a): only short, closed ones count.
        val charLiteralOnly = quote == '\'' && language in CHAR_LITERAL_LANGUAGES
        if (charLiteralOnly && start + 1 < n && text[start + 1] != '\\') {
            // Unescaped: exactly one character between the quotes.
            return if (start + 2 < n && text[start + 2] == '\'') start + 3 else start
        }
        val limit = if (charLiteralOnly) minOf(n, start + 10) else n
        val multiline = quote == '`'
        var i = start + 1
        while (i < limit) {
            val ch = text[i]
            when {
                ch == '\\' -> i += 2
                ch == quote -> return i + 1
                ch == '\n' && !multiline -> return if (charLiteralOnly) start else i
                else -> i++
            }
        }
        return if (charLiteralOnly) start else n
    }

    private val CHAR_LITERAL_LANGUAGES = setOf(
        CodeLanguage.KOTLIN, CodeLanguage.JAVA, CodeLanguage.C_FAMILY, CodeLanguage.RUST, CodeLanguage.GO
    )
}
