package app.subprism.core

/** 完整文件预览的语法高亮：只看单行，够用且快。 */
object Highlight {
    enum class Kind { KEY, STRING, NUMBER, LITERAL, COMMENT, PUNCTUATION, RULE_TYPE, POLICY }

    class Token(val start: Int, val end: Int, val kind: Kind)

    private val rule = Regex("""^\s*-\s+(['"]?)([A-Z][A-Z0-9-]+),(.+?)\1\s*$""")
    private val number = Regex("""[+-]?\d+(\.\d+)?""")
    private val literals = setOf("true", "false", "null", "~")

    fun tokens(line: String): List<Token> = ruleTokens(line) ?: yamlTokens(line)

    /** 规则行：- '类型,值,策略[,no-resolve]' */
    private fun ruleTokens(line: String): List<Token>? {
        val match = rule.find(line) ?: return null
        val type = match.groups[2]!!
        val body = match.groups[3]!!
        val policyEnd = body.range.last + 1 - if (body.value.endsWith(",no-resolve")) ",no-resolve".length else 0
        val policyStart = line.lastIndexOf(',', policyEnd - 1) + 1
        return buildList {
            add(Token(0, type.range.first, Kind.PUNCTUATION))
            add(Token(type.range.first, type.range.last + 1, Kind.RULE_TYPE))
            add(Token(policyStart, policyEnd, Kind.POLICY))
            if (policyEnd < line.length) add(Token(policyEnd, line.length, Kind.PUNCTUATION))
        }
    }

    private fun yamlTokens(line: String): List<Token> {
        val out = mutableListOf<Token>()
        var depth = 0 // 行内的 {} 和 [] 层数；只有在里面，逗号和括号才是分隔符
        var i = 0
        fun endsKey(at: Int) = at < line.length && line[at] == ':' && (at + 1 == line.length || line[at + 1] == ' ')
        while (i < line.length) {
            val c = line[i]
            when {
                c == ' ' -> i++
                c == '#' && (i == 0 || line[i - 1] == ' ') -> { out += Token(i, line.length, Kind.COMMENT); i = line.length }
                c in "{[" -> { depth++; out += Token(i, ++i, Kind.PUNCTUATION) }
                depth > 0 && c in "}]," -> { if (c != ',') depth--; out += Token(i, ++i, Kind.PUNCTUATION) }
                c == ':' || c == '-' && (i + 1 == line.length || line[i + 1] == ' ') -> out += Token(i, ++i, Kind.PUNCTUATION)
                c == '"' || c == '\'' -> {
                    var end = i + 1
                    while (end < line.length && line[end] != c) end += if (c == '"' && line[end] == '\\') 2 else 1
                    end = minOf(end + 1, line.length)
                    out += Token(i, end, if (endsKey(end)) Kind.KEY else Kind.STRING)
                    i = end
                }
                else -> {
                    var end = i + 1
                    while (end < line.length && !endsKey(end) && !(depth > 0 && line[end] in ",}]") && !(line[end] == '#' && line[end - 1] == ' ')) end++
                    val text = line.substring(i, end).trimEnd()
                    when {
                        endsKey(end) -> out += Token(i, end, Kind.KEY)
                        text in literals -> out += Token(i, i + text.length, Kind.LITERAL)
                        number.matches(text) -> out += Token(i, i + text.length, Kind.NUMBER)
                    }
                    i = end
                }
            }
        }
        return out
    }
}
