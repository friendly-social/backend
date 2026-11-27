@file:DependsOn("org.commonmark:commonmark:0.32.0")
@file:CompilerOptions("-Xcontext-sensitive-resolution")

import kotlin.time.measureTime
import org.commonmark.parser.Parser
import org.commonmark.renderer.markdown.MarkdownRenderer
import org.commonmark.renderer.html.HtmlRenderer
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Node
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.ThematicBreak
import org.commonmark.node.HtmlInline
import org.commonmark.node.HtmlBlock
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.LinkReferenceDefinition
import org.commonmark.node.CustomBlock
import org.commonmark.node.CustomNode

val parser = Parser.builder().build()

val node = parser.parse("""
# Hi, ![](friendly://entity?id=0)

<friendly-entity id="1"></friendly-entity>
""")

data class EntityId(val id: Long)

sealed interface ExtractEntitiesResult {
    data object Fail : ExtractEntitiesResult
    data class Ok(val entities: List<EntityId>) : ExtractEntitiesResult
}

fun extractEntities(node: Node): ExtractEntitiesResult {
    val entities = mutableListOf<EntityId>()
    var fail = false
    node.accept(object : AbstractVisitor() {
        override fun visit(htmlInline: HtmlInline) {
            val id = extractHtmlId(htmlInline)
            if (id != null) {
                entities += id
            }
            // if (id == null) {
            //     fail = true
            // } else {
            //     entities += id
            // }
        }
        override fun visit(image: Image) {
            val id = extractMarkdownId(image)
            if (id == null) {
                fail = true
            } else {
                entities += id
            }
        }
    })
    if (fail) {
        return ExtractEntitiesResult.Fail
    }
    return ExtractEntitiesResult.Ok(entities)
}

// todo: migrate to tetriary result (ok, skip, fail)
fun extractHtmlId(htmlInline: HtmlInline): EntityId? {
    val parser = MiniParser.Context(htmlInline.literal)
    val tag = nextTag(parser).or { return null }
    if (tag !is Open) return null
    if (tag.name != "friendly-entity") return null
    val long = tag.attributes["id"]?.toLongOrNull() ?: return null
    return EntityId(long)
}

val imageEntityPrefix = "friendly://entity?id="

fun extractMarkdownId(image: Image): EntityId? {
    if (!image.destination.startsWith(imageEntityPrefix)) return null
    val id = image.destination.removePrefix(imageEntityPrefix)
    val idLong = id.toLongOrNull() ?: return null
    return EntityId(idLong)
}

println(extractEntities(node))

sealed interface NextTag {
    data class Open(
        val name: String,
        val attributes: Map<String, String>,
    ) : NextTag
    data class Close(
        val name: String,
    ) : NextTag
}

fun nextTag(parser: MiniParser.Context): MiniParser.Result<NextTag> {
    val closeTag = MiniParser.peek(parser) { startCloseTag(parser) }
    if (closeTag.result is MiniParser.Ok) {
        val closeTag = nextCloseTag(parser).or { return it }
        val result = NextTag.Close(closeTag.name)
        return MiniParser.Ok(result)
    }
    val openTag = MiniParser.peek(parser) { startOpenTag(parser) }
    if (openTag.result is MiniParser.Ok) {
        val openTag = nextOpenTag(parser).or { return it }
        val result = NextTag.Open(openTag.name, openTag.attributes)
        return MiniParser.Ok(result)
    }
    val messages = (closeTag.after.messages + openTag.after.messages)
        .joinToString(separator = "\n") { message -> "* $message" }
    return MiniParser.report(
        parser,
        "One of these should be true:\n$messages"
    )
}

data class NextOpenTag(
    val name: String,
    val attributes: Map<String, String>,
)

fun nextOpenTag(parser: MiniParser.Context): MiniParser.Result<NextOpenTag> {
    startOpenTag(parser).or { return it }
    val name = nextTagName(parser).or { return it }
    val attributes = nextAttributeList(parser).or { return it }
    eatWhitespace(parser)
    endOpenTag(parser).or { return it }
    val openTag = NextOpenTag(name, attributes.map)
    return MiniParser.Ok(openTag)
}

data class NextCloseTag(
    val name: String,
)

fun nextCloseTag(parser: MiniParser.Context): MiniParser.Result<NextCloseTag> {
    startCloseTag(parser).or { return it }
    val name = nextTagName(parser).or { return it }
    eatWhitespace(parser)
    endCloseTag(parser).or { return it }
    val closeTag = NextCloseTag(name)
    return MiniParser.Ok(closeTag)
}

fun nextTagName(parser: MiniParser.Context): MiniParser.Result<String> {
    var tagName = ""
    if (MiniParser.caret(parser)?.isLetter() != true) {
        return MiniParser.reportAt(parser, "Tag name must start with letter")
    }
    tagName += MiniParser.caret(parser)
    while (true) {
        val char = MiniParser.advance(parser) ?: break
        if (char == '>' || char == '/' || char.isWhitespace()) {
            break
        }
        tagName += char
    }
    if (tagName.isEmpty()) {
        return MiniParser.reportAt(parser, "Expected tag name")
    }
    tagName = tagName.lowercase()
    return MiniParser.Ok(tagName)
}

data class NextAttributeList(
    val map: Map<String, String>
)

fun nextAttributeList(
    parser: MiniParser.Context,
): MiniParser.Result<NextAttributeList> {
    val attributes = mutableMapOf<String, String>()
    while (true) {
        eatWhitespace(parser)
        val char = MiniParser.caret(parser) ?: break
        if (char == '>' || char == '/') {
            break
        }
        val attribute = nextAttribute(parser).or { return it }
        attributes.putIfAbsent(attribute.name, attribute.value)
    }
    val result = NextAttributeList(attributes)
    return MiniParser.Ok(result)
}

data class NextAttribute(val name: String, val value: String)

fun nextAttribute(parser: MiniParser.Context): MiniParser.Result<NextAttribute> {
    val name = nextAttributeName(parser).or { return it }
    val value = nextAttributeValue(parser).or { return it }
    val result = NextAttribute(name, value)
    return MiniParser.Ok(result)
}

fun nextAttributeName(parser: MiniParser.Context): MiniParser.Result<String> {
    var name = ""
    var char = MiniParser.caret(parser)
    while (true) {
        char ?: break
        if (char == '>' || char == '/' || char == '=' || char.isWhitespace()) {
            break
        }
        name += char
        char = MiniParser.advance(parser)
    }
    if (name.isEmpty()) {
        return MiniParser.reportAt(parser, "Tag cannot be empty")
    }
    name = name.lowercase()
    return MiniParser.Ok(name)
}

fun nextAttributeValue(parser: MiniParser.Context): MiniParser.Result<String> {
    var value = ""
    eatWhitespace(parser)
    if (MiniParser.caret(parser) != '=') {
        return MiniParser.Ok(value)
    }
    MiniParser.advance(parser)
    eatWhitespace(parser)
    val quote = when (MiniParser.caret(parser)) {
        '\'' -> '\''
        '"' -> '"'
        else -> null
    }
    if (quote != null) MiniParser.advance(parser)
    while (true) {
        val char = MiniParser.caret(parser)
        if (char == null) {
            if (quote == null) break
            return MiniParser.reportAt(parser, "Unclosed quote")
        }
        if (quote == null) {
            if (char == '>' || char.isWhitespace()) {
                break
            }
        }
        if (char == quote) {
            MiniParser.advance(parser)
            break
        }
        value += char
        MiniParser.advance(parser)
    }
    return MiniParser.Ok(value)
}

fun startOpenTag(parser: MiniParser.Context): MiniParser.Result<Unit> {
    MiniParser.consume(parser, "<").or {
        return MiniParser.reportAt(parser, "Expected '<'")
    }
    return MiniParser.Ok(Unit)
}

fun endOpenTag(parser: MiniParser.Context): MiniParser.Result<Unit> {
    if (MiniParser.consume(parser, ">") is MiniParser.Ok) {
        return MiniParser.Ok(Unit)
    }
    if (MiniParser.consume(parser, "/>") is MiniParser.Ok) {
        return MiniParser.Ok(Unit)
    }
    return MiniParser.reportAt(parser, "Expected '>' or '/>'")
}

fun startCloseTag(parser: MiniParser.Context): MiniParser.Result<Unit> {
    MiniParser.consume(parser, "</").or {
        return MiniParser.reportAt(parser, "Expected '</'")
    }
    return MiniParser.Ok(Unit)
}

fun endCloseTag(parser: MiniParser.Context): MiniParser.Result<Unit> {
    MiniParser.consume(parser, ">").or {
        return MiniParser.reportAt(parser, "Expected '>'")
    }
    return MiniParser.Ok(Unit)
}

fun eatWhitespace(parser: MiniParser.Context) {
    var char = MiniParser.caret(parser)
    while (true) {
        char ?: break
        if (!char.isWhitespace()) {
            break
        }
        char = MiniParser.advance(parser)
    }
}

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

// val renderer = MarkdownRenderer.builder().build()
val renderer = HtmlRenderer.builder().build()

run {
    val parser = MiniParser.Context("<hi test hi=hi lol=\"kek\"")
    val n = 1_000_000
    val time = measureTime {
        repeat(n) {
            MiniParser.peek(parser) { nextTag(parser) }
        }
    }
    println("Executed $n times in $time")
}

println(renderer.render(node))

while (true) {
    print("Enter HTML tag to parse: ")
    val line = readlnOrNull() ?: break
    val parser = MiniParser.Context(line)
    when (val result = nextTag(parser)) {
        is MiniParser.Fail -> println("Fail. ${parser.messages.joinToString()}")
        is MiniParser.Ok -> println("Ok: $result")
    }
}
