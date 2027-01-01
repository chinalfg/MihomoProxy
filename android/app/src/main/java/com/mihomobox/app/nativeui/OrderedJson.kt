package com.mihomobox.app.nativeui

/**
 * 保序 JSON 值模型，给配置表单（/structure）用。
 *
 * 后端 structure 接口按 YAML 原文键序下发、按草稿键序写回，键序有
 * 意义；org.json 的 JSONObject 内部是 HashMap，解析再序列化会把
 * 字段顺序洗乱，所以表单全程用这里的 JVal + Api.requestText 原始
 * 文本通道，不碰 org.json。
 *
 * JObj/JArr 是可变结构：表单改动直接写进草稿对象，再 bump 版本号
 * 触发重组（见 ProfileEditor 的 tick），避免每次按键深拷贝整区
 * （rules 可能几千条）。数字保留原始文本（JNum.raw），不经 Double
 * 往返，端口/间隔等整数不会变成 7890.0。
 */
sealed class JVal {
    fun deepCopy(): JVal = when (this) {
        is JObj -> JObj(entries.map { it.first to it.second.deepCopy() }.toMutableList())
        is JArr -> JArr(items.map { it.deepCopy() }.toMutableList())
        is JStr -> JStr(value)
        is JNum -> JNum(raw)
        is JBool -> JBool(value)
        JNull -> JNull
    }

    fun toJson(): String {
        val sb = StringBuilder()
        writeJson(sb)
        return sb.toString()
    }

    internal fun writeJson(sb: StringBuilder) {
        when (this) {
            is JObj -> {
                sb.append('{')
                entries.forEachIndexed { i, (k, v) ->
                    if (i > 0) sb.append(',')
                    writeJsonString(sb, k)
                    sb.append(':')
                    v.writeJson(sb)
                }
                sb.append('}')
            }
            is JArr -> {
                sb.append('[')
                items.forEachIndexed { i, v ->
                    if (i > 0) sb.append(',')
                    v.writeJson(sb)
                }
                sb.append(']')
            }
            is JStr -> writeJsonString(sb, value)
            is JNum -> sb.append(raw)
            is JBool -> sb.append(if (value) "true" else "false")
            JNull -> sb.append("null")
        }
    }
}

class JObj(val entries: MutableList<Pair<String, JVal>> = mutableListOf()) : JVal() {
    fun get(key: String): JVal? = entries.firstOrNull { it.first == key }?.second
    fun has(key: String): Boolean = entries.any { it.first == key }

    /** 有则原地换值（保位置），无则追加到末尾。 */
    fun set(key: String, value: JVal) {
        val idx = entries.indexOfFirst { it.first == key }
        if (idx >= 0) entries[idx] = key to value else entries.add(key to value)
    }

    fun remove(key: String) {
        entries.removeAll { it.first == key }
    }

    fun renameKey(old: String, new: String) {
        val idx = entries.indexOfFirst { it.first == old }
        if (idx >= 0) entries[idx] = new to entries[idx].second
    }

    fun str(key: String): String = (get(key) as? JStr)?.value ?: ""
    fun bool(key: String): Boolean = (get(key) as? JBool)?.value ?: false
    fun keys(): List<String> = entries.map { it.first }
}

class JArr(val items: MutableList<JVal> = mutableListOf()) : JVal()

class JStr(var value: String) : JVal()

/** 数字保留原始文本；[isInt] 决定表单用整数还是小数键盘。 */
class JNum(var raw: String) : JVal() {
    val isInt: Boolean get() = raw.none { it == '.' || it == 'e' || it == 'E' }
    fun toLongOrNull(): Long? = raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
}

class JBool(var value: Boolean) : JVal()

object JNull : JVal()

private fun writeJsonString(sb: StringBuilder, s: String) {
    sb.append('"')
    for (c in s) {
        when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            else -> {
                if (c < ' ') {
                    sb.append("\\u")
                    sb.append(c.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(c)
                }
            }
        }
    }
    sb.append('"')
}

/** 解析 JSON 文本为保序 JVal；格式错误抛 IllegalArgumentException。 */
fun parseJVal(text: String): JVal {
    val p = JParser(text)
    p.skipWs()
    val v = p.parseValue()
    p.skipWs()
    if (!p.atEnd()) throw IllegalArgumentException("JSON 尾部有多余内容")
    return v
}

private class JParser(private val text: String) {
    private var pos = 0

    fun atEnd(): Boolean = pos >= text.length

    fun skipWs() {
        while (pos < text.length && text[pos] in " \t\n\r") pos++
    }

    private fun peek(): Char =
        if (pos < text.length) text[pos] else throw IllegalArgumentException("JSON 意外结束")

    private fun expect(c: Char) {
        if (peek() != c) throw IllegalArgumentException("JSON 格式错误：期望 $c")
        pos++
    }

    fun parseValue(): JVal = when (peek()) {
        '{' -> parseObj()
        '[' -> parseArr()
        '"' -> JStr(parseString())
        't' -> { expectWord("true"); JBool(true) }
        'f' -> { expectWord("false"); JBool(false) }
        'n' -> { expectWord("null"); JNull }
        else -> parseNum()
    }

    private fun expectWord(word: String) {
        if (!text.startsWith(word, pos)) throw IllegalArgumentException("JSON 格式错误")
        pos += word.length
    }

    private fun parseObj(): JObj {
        expect('{')
        val obj = JObj()
        skipWs()
        if (peek() == '}') {
            pos++
            return obj
        }
        while (true) {
            skipWs()
            val key = parseString()
            skipWs()
            expect(':')
            skipWs()
            obj.entries.add(key to parseValue())
            skipWs()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return obj
                }
                else -> throw IllegalArgumentException("JSON 对象格式错误")
            }
        }
    }

    private fun parseArr(): JArr {
        expect('[')
        val arr = JArr()
        skipWs()
        if (peek() == ']') {
            pos++
            return arr
        }
        while (true) {
            skipWs()
            arr.items.add(parseValue())
            skipWs()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return arr
                }
                else -> throw IllegalArgumentException("JSON 数组格式错误")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) throw IllegalArgumentException("JSON 字符串未闭合")
            val c = text[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) throw IllegalArgumentException("JSON 转义未闭合")
                    when (val e = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) {
                                throw IllegalArgumentException("JSON \\u 转义不完整")
                            }
                            var code = text.substring(pos, pos + 4).toIntOrNull(16)
                                ?: throw IllegalArgumentException("JSON \\u 转义非法")
                            pos += 4
                            // 代理对：高代理后跟 \uXXXX 低代理则合并
                            if (code in 0xD800..0xDBFF &&
                                pos + 6 <= text.length &&
                                text[pos] == '\\' && text[pos + 1] == 'u'
                            ) {
                                val low = text.substring(pos + 2, pos + 6).toIntOrNull(16)
                                if (low != null && low in 0xDC00..0xDFFF) {
                                    pos += 6
                                    code = 0x10000 + ((code - 0xD800) shl 10) + (low - 0xDC00)
                                    sb.appendCodePoint(code)
                                    continue
                                }
                            }
                            sb.append(code.toChar())
                        }
                        else -> throw IllegalArgumentException("JSON 转义非法：\\$e")
                    }
                }
                else -> sb.append(c)
            }
        }
    }

    private fun parseNum(): JNum {
        val start = pos
        if (peek() == '-') pos++
        while (pos < text.length && text[pos] in "0123456789.eE+-") pos++
        if (pos == start) throw IllegalArgumentException("JSON 值格式错误")
        return JNum(text.substring(start, pos))
    }
}
