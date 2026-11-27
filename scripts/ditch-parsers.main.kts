sealed interface ExtractHtmlId {
    data object Skip : ExtractHtmlId
    data class Fail(val message: String) : ExtractHtmlId
    data class Ok(val id: Long) : ExtractHtmlId
}

fun extractHtmlId(source: String): ExtractHtmlId {
    val prefix = "<friendly-entity "
    if (!source.startsWith(prefix)) return ExtractHtmlId.Skip
    var index = prefix.length
    while (true) {
        if (source.getOrNull(index)?.isWhitespace() != true) break
        index++
    }
    val idPrefix = "id=\""
    if (!source.startsWith(idPrefix, index)) {
        return ExtractHtmlId.Fail(
            "Expected attribute id at $index. " +
            "Value must be surrounded with double-quotes",
        )
    }
    index += idPrefix.length
    if (source.getOrNull(index)?.isDigit() != true) {
        return ExtractHtmlId.Fail("Expected positive number for id at $index")
    }
    val numberString = StringBuilder(source[index].toString())
    index++
    while (true) {
        var char = source.getOrNull(index) ?: break
        if (!char.isDigit()) break
        numberString.append(char)
        index++
    }
    val number = numberString.toString().toLongOrNull() ?:
        return ExtractHtmlId.Fail("Int64 number overflow at $index")
    if (source.getOrNull(index) != '"') {
        return ExtractHtmlId.Fail("Expected quote closure $index")
    }
    index++
    while (true) {
        if (source.getOrNull(index)?.isWhitespace() != true) break
        index++
    }
    if (source.getOrNull(index) != '>') {
        return ExtractHtmlId.Fail("Expected >")
    }
    return ExtractHtmlId.Ok(number)
}

while (true) {
    print("HTML to parse: ")
    when (val result = extractHtmlId(readlnOrNull() ?: break)) {
        is ExtractHtmlId.Skip -> println("Skip")
        is ExtractHtmlId.Fail -> println("Fail. ${result.message}")
        is ExtractHtmlId.Ok -> println("Ok: ${result.id}")
    }
}
