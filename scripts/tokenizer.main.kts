object MiniTokenizer {
    data class Context(
        val source: String,
        var index: Int = 0,
        var messages: MutableList<String> = mutableListOf(),
    ) {
        fun clone(): Context = Context(
            source = source,
            index = index,
            messages = messages.toMutableList(),
        )
        fun take(from: Context) {
            require(this.source == from.source)
            this.index = from.index
            this.messages = from.messages
        }
    }
    sealed interface Result<out T>
    data object Fail : Result<Nothing>
    data class Ok<out T>(val value: T) : Result<T>
}

inline fun <T> MiniTokenizer.Result<T>.or(block: (MiniTokenizer.Fail) -> T): T {
    return when (this) {
        is MiniTokenizer.Fail -> block(this)
        is MiniTokenizer.Ok -> value
    }
}

interface Token {
    data class Boolean(val value: kotlin.Boolean) : Token
    data class Number(val value: kotlin.String) : Token
    data class String(val value: kotlin.String) : Token
    data class Identifier(val string: kotlin.String) : Token
}

fun tokenize(tokenizer: MiniTokenizer.Context): MiniTokenizer.Result<List<Token>> {
    val token = nextToken(tokenizer).or { return it }
    if (tokenizer.source.length != tokenizer.index) {
        tokenizer.messages += "Trailing unparsed characters at ${tokenizer.index}"
        return MiniTokenizer.Fail
    }
    val tokens = listOf(token)
    return MiniTokenizer.Ok(tokens)
}

fun nextToken(tokenizer: MiniTokenizer.Context): MiniTokenizer.Result<Token> {
    val booleanTokenizer = tokenizer.clone()
    val boolean = nextBoolean(booleanTokenizer)
    if (boolean is MiniTokenizer.Ok) {
        tokenizer.take(booleanTokenizer)
        return boolean
    }
    val numberTokenizer = tokenizer.clone()
    val number = nextNumber(numberTokenizer)
    if (number is MiniTokenizer.Ok) {
        tokenizer.take(numberTokenizer)
        return number
    }
    val stringTokenizer = tokenizer.clone()
    val string = nextString(stringTokenizer)
    if (string is MiniTokenizer.Ok) {
        tokenizer.take(stringTokenizer)
        return string
    }
    tokenizer.messages += "Cannot parse token.\n" +
        "For Boolean:\n" +
        booleanTokenizer.messages
            .joinToString("\n") { message -> "* $message" }
            .prependIndent() +
        "\nFor Number:\n" +
        numberTokenizer.messages
            .joinToString("\n") { message -> "* $message" }
            .prependIndent() +
        "\nFor String:\n" +
        stringTokenizer.messages
            .joinToString("\n") { message -> "* $message" }
            .prependIndent()
    return MiniTokenizer.Fail
}

fun nextBoolean(tokenizer: MiniTokenizer.Context): MiniTokenizer.Result<Token.Boolean> {
    if (tokenizer.source.startsWith("true", tokenizer.index)) {
        tokenizer.index += "true".length
        val token = Token.Boolean(value = true)
        return MiniTokenizer.Ok(token)
    }
    if (tokenizer.source.startsWith("false", tokenizer.index)) {
        tokenizer.index += "false".length
        val token = Token.Boolean(value = false)
        return MiniTokenizer.Ok(token)
    }
    tokenizer.messages += "Expected either 'true' or 'false' at ${tokenizer.index}"
    return MiniTokenizer.Fail
}

fun nextNumber(tokenizer: MiniTokenizer.Context): MiniTokenizer.Result<Token.Number> {
    if (tokenizer.source.getOrNull(tokenizer.index)?.isDigit() != true) {
        tokenizer.messages += "Expected a digit at ${tokenizer.index}"
        return MiniTokenizer.Fail
    }
    if (
        tokenizer.source.getOrNull(tokenizer.index) == '0' &&
        tokenizer.source.getOrNull(tokenizer.index + 1) != '.'
    ) {
        tokenizer.messages += "Cannot start a number with 0 at ${tokenizer.index}"
        return MiniTokenizer.Fail
    }
    var result = tokenizer.source[tokenizer.index].toString()
    tokenizer.index++
    while (true) {
        val char = tokenizer.source.getOrNull(tokenizer.index) ?: break
        if (!char.isDigit()) break
        result += char
        tokenizer.index++
    }
    if (tokenizer.source.getOrNull(tokenizer.index) == '.') {
        tokenizer.index++
        if (tokenizer.source.getOrNull(tokenizer.index)?.isDigit() != true) {
            tokenizer.messages += "Expected a digit after . at ${tokenizer.index}"
            return MiniTokenizer.Fail
        }
        result += "." + tokenizer.source.getOrNull(tokenizer.index)
        tokenizer.index++
        while (true) {
            val char = tokenizer.source.getOrNull(tokenizer.index) ?: break
            if (!char.isDigit()) break
            result += char
            tokenizer.index++
        }
    }
    val number = Token.Number(result)
    return MiniTokenizer.Ok(number)
}

fun nextString(
    tokenizer: MiniTokenizer.Context,
): MiniTokenizer.Result<Token.String> {
    if (tokenizer.source.getOrNull(tokenizer.index) != '"') {
        tokenizer.messages += "String should start with '\"' at ${tokenizer.index}"
        return MiniTokenizer.Fail
    }
    tokenizer.index++
    var value = ""
    while (true) {
        val char = tokenizer.source.getOrNull(tokenizer.index)
        if (char == null) {
            tokenizer.messages += "String should end with '\"' at ${tokenizer.index}"
            return MiniTokenizer.Fail
        }
        if (char == '\\') {
            tokenizer.index++
            val escaped = tokenizer.source.getOrNull(tokenizer.index)
            if (escaped == null) {
                tokenizer.messages += "Unexpected EOF after escape at ${tokenizer.index}"
                return MiniTokenizer.Fail
            }
            value += escaped
            tokenizer.index++
            continue
        }
        tokenizer.index++
        if (char == '"') break
        value += char
    }
    val string = Token.String(value)
    return MiniTokenizer.Ok(string)
}

while (true) {
    print("Enter string to parse: ")
    val line = readlnOrNull() ?: break
    val tokenizer = MiniTokenizer.Context(line)
    when (val parsed = tokenize(tokenizer)) {
        is MiniTokenizer.Fail -> println("Fail. ${tokenizer.messages.joinToString("\n")}")
        is MiniTokenizer.Ok -> println(parsed)
    }
}

println()
