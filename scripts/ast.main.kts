@file:Import("parsers.main.kts")

/**
 * Mini Parser library that helps to reduce boilerplate when writing parsers,
 * yet still keep code as simple as possible.
 */
object MiniAST {

    interface Node {
        val uniqueType: String
    }

    interface ParentNode : Node {
        override val uniqueType: String
        val children: MutableList<Node>
    }

    data class Root(
        override val children: MutableList<Node>,
    ) : ParentNode {
        override val uniqueType = "miniast.root"
    }

    data class Source(
        val string: String,
    ) : Node {
        override val uniqueType = Companion.uniqueType

        companion object {
            val uniqueType = "miniast.source"
        }
    }

    data class Processor(val plugins: List<Plugin> = emptyList()) {
        fun with(plugin: Plugin): Processor {
            return Processor(plugins = plugins + plugin)
        }

        fun process(source: String): Root {
            val root = Root(
                children = mutableListOf(
                    Source(source),
                )
            )
            process(root)
            return root
        }

        fun process(root: Root) {
            for (plugin in plugins) {
                plugin.process(root)
            }
        }
    }

    interface Plugin {
        fun process(root: Root)
    }
}

object Markdown : MiniAST.Plugin {
    sealed interface Node {
        data class Text(val startOffset: Int, val endOffset: Int) : Node
        data class Linebreak(val startOffset: Int, val endOffset: Int) : Node
    }

    override fun process(root: MiniAST.Root) {
        require(root.children.size == 1)
        require(root.children[0].uniqueType == MiniAST.Source.uniqueType)
        val string = (root.children[0] as MiniAST.Source).string
        val parser = MiniParser.Context(string)
        val lines = mutableListOf<String>()
        while (true) {
            var line = ""
            var char = MiniParser.caret(parser)
            while (true) {
                char ?: break
                if (char.isWhitespace()) break
            }
            while (MiniParser.caret(parser)?.isWhitespace() == true) {
                MiniParser.advance(parser)
            }
        }
        println("Hi!")
    }
}

val processor = MiniAST.Processor()
    .with(MarkdownParser)

while (true) {
    print("Enter string to parse: ")
    val line = readlnOrNull() ?: break
    val parsed = processor.process(line)
    println(parsed)
}

println()
