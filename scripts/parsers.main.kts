/**
 * Mini Parser library that helps to reduce boilerplate when writing parsers,
 * yet still keep code as simple as possible.
 */
object MiniParser {

    data class Context(
        val source: String,
        var index: Int = 0,
        var messages: MutableList<String> = mutableListOf(),
    )

    sealed interface Result<out T>
    data object Fail : Result<Nothing>
    data class Ok<out T>(val value: T) : Result<T>

    data class Peek<T>(
        val result: T,
        val after: Context,
    )

    inline fun <T> peek(
        parser: Context,
        block: () -> T,
    ): Peek<T> {
        val index = parser.index
        val messages = parser.messages
        parser.messages = mutableListOf()
        return try {
            val result = block()
            val newParser = Context(parser.source, parser.index, parser.messages)
            Peek(result, newParser)
        } finally {
            parser.index = index
            parser.messages = messages
        }
    }

    inline fun <T> transaction(
        parser: Context,
        crossinline block: () -> Result<T>,
    ): Result<T> {
        val index = parser.index
        val messages = parser.messages
        parser.messages = mutableListOf()
        return when (val result = block()) {
            is MiniParser.Fail -> {
                messages += parser.messages
                parser.messages = messages
                parser.index = index
                result
            }
            is MiniParser.Ok -> {
                messages += parser.messages
                parser.messages = messages
                result
            }
        }
    }

    fun report(parser: Context, message: String): Fail {
        parser.messages += message
        return Fail
    }

    fun reportAt(parser: Context, message: String): Fail {
        parser.messages += "$message at ${parser.index}"
        return Fail
    }

    fun caret(parser: Context): Char? {
        return parser.source.getOrNull(parser.index)
    }

    fun advance(parser: Context, by: Int = 1): Char? {
        parser.index += by
        return parser.source.getOrNull(parser.index)
    }

    fun consume(parser: Context, prefix: String): Result<Unit> {
        if (startsWith(parser, prefix)) {
            advance(parser, by = prefix.length)
            return Ok(Unit)
        } else {
            return Fail
        }
    }

    fun startsWith(parser: Context, prefix: String): Boolean {
        return parser.source.startsWith(prefix, parser.index)
    }
}

inline fun <T> MiniParser.Result<T>.or(block: (MiniParser.Fail) -> T): T {
    return when (this) {
        is MiniParser.Fail -> block(this)
        is MiniParser.Ok -> value
    }
}

