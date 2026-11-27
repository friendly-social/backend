object Parser {
    data class Context(
        val source: String,
        var offset: Int = 0,
        var line: Int = 0,
        var row: Int = 0,
        val diagnostics: MutableList<Diagnostic> = mutableListOf(),
    )

    fun parse(source: String): Root {
        val parser = Context(source)
        val startPosition = position(parser)
        val children = mutableListOf<Node>()

        while (true) {
            if (parser.offset == parser.source.length) break
            when {
                peekHeading(parser) -> {
                    children += nextHeading(parser)
                }
                else -> {
                    children += nextLine(parser)
                }
            }
        }
        val endPosition = position(parser)
        val root = Root(startPosition, endPosition, children)
        findParagraphs(source, root)
        return root
    }

    fun peekHeading(parser: Context): Boolean {
        require(parser.row == 0) { position(parser).toString() }
        return parser.source.startsWith("# ", parser.offset)
    }

    fun nextHeading(parser: Context): Heading {
        require(peekHeading(parser))
        val startPosition = position(parser)
        advance(parser, by = 2)
        while (true) {
            val char = parser.source.getOrNull(parser.offset)
            if (char == null) break
            if (char == '\n') break
            advance(parser)
        }
        val endPosition = position(parser)
        advance(parser) // either OVER newline, or to EOF
        return Heading(startPosition, endPosition)
    }

    fun nextLine(parser: Context): Line {
        val startPosition = position(parser)
        while (true) {
            val char = parser.source.getOrNull(parser.offset) ?: break
            if (char == '\n') break
            advance(parser)
        }
        val endPosition = position(parser)
        advance(parser)
        return Line(startPosition, endPosition)
    }

    // Removes all Line elements
    fun findParagraphs(
        source: String,
        root: Root,
    ) {
        val nodes = mutableListOf<Node>()
        for (i in root.children.indices) {
            val previous = nodes.lastOrNull()
            val node = root.children[i]
            if (node !is Line) {
                nodes += node
                continue
            }
            if (content(source, node).isBlank()) {
                nodes += node
                continue
            }
            if (previous is Paragraph) {
                previous.endPosition = node.endPosition
            } else {
                nodes += Paragraph(
                    node.startPosition,
                    node.endPosition,
                )
            }
        }
        nodes.removeAll { node -> node is Line }
        root.children = nodes
    }

    fun advance(parser: Context, by: Int = 1) {
        require(parser.offset <= parser.source.length)
        if (parser.offset == parser.source.length) return
        val byCoerced = by.coerceAtMost(parser.source.length - parser.offset)
        // If we are standing on \n it is intentionally going in that span
        // if we land at \n it is intentionally skipped
        val skipOver = parser.source.substring(
            parser.offset,
            parser.offset + byCoerced,
        )
        val newLines = skipOver.count { char -> char == '\n' }
        if (newLines == 0) {
            parser.row += byCoerced
        } else {
            parser.line += newLines
            parser.row = byCoerced - skipOver.lastIndexOf('\n') - 1
        }
        parser.offset += byCoerced
    }

    fun position(parser: Context): Position {
        return Position(parser.offset, parser.line, parser.row)
    }

    // tree helpers

    interface Node {
        var startPosition: Position
        var endPosition: Position
    }

    interface ParentNode : Node {
        override var startPosition: Position
        override var endPosition: Position
        var children: MutableList<Node>
    }

    data class Root(
        override var startPosition: Position,
        override var endPosition: Position,
        override var children: MutableList<Node>,
    ) : ParentNode

    data class Heading(
        override var startPosition: Position,
        override var endPosition: Position,
    ) : Node

    // Temp node
    data class Line(
        override var startPosition: Position,
        override var endPosition: Position,
    ) : Node

    data class Paragraph(
        override var startPosition: Position,
        override var endPosition: Position,
    ) : Node

    data class Position(
        val offset: Int,
        val line: Int,
        val row: Int,
    )

    fun content(
        source: String,
        node: Node,
    ): String {
        return source.substring(
            node.startPosition.offset,
            node.endPosition.offset,
        )
    }
}


data class Diagnostic(
    val message: String,
    val index: Int,
    val severity: Severity,
    val children: List<Diagnostic>,
)

sealed interface Severity {
    data object Error : Severity
    data object Warning : Severity
    data object Info : Severity
}

while (true) {
    println("Enter markdown to parse: ")
    val markdown = StringBuilder()
    while (true) {
        print("|| ")
        markdown.appendLine(readlnOrNull() ?: break)
    }
    val source = markdown.toString()
    val root = Parser.parse(source)
    println()
    printNode(source, root)
    println()
    // when (val result = nextTag(parser)) {
    //     is MiniParser.Fail -> println("Fail. ${parser.messages.joinToString()}")
    //     is MiniParser.Ok -> println("Ok: $result")
    // }
}

fun printNode(
    source: String,
    node: Parser.Node,
    indent: Int = 0,
) {
    val indentString = "".padStart(indent)
    val tag = "${node::class.simpleName}:"
    when (node) {
        is Parser.ParentNode -> {
            println(tag.prependIndent(indentString))
            for (child in node.children) {
                printNode(source, child, indent = indent + 4)
            }
        }
        else -> {
            val content = Parser.content(source, node)
            if ('\n' in content) {
                val message = tag + "\n" + content.prependIndent("| ")
                println(message.prependIndent(indentString))
            } else {
                val message = tag + " " + content
                println(message.prependIndent(indentString))
            }
        }
    }
}
