@file:DependsOn("tools.jackson.dataformat:jackson-dataformat-cbor:3.3.0")
@file:DependsOn("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

import tools.jackson.dataformat.cbor.CBORMapper
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.StringNode
import tools.jackson.databind.node.ObjectNode
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.NullNode
import tools.jackson.databind.node.BooleanNode
import tools.jackson.databind.node.IntNode
import tools.jackson.databind.node.LongNode
import tools.jackson.databind.node.DoubleNode
import tools.jackson.databind.node.ShortNode
import tools.jackson.databind.node.FloatNode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.long
import kotlinx.serialization.json.double
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.encodeToString
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

val jsonObject = buildJsonObject {
    put("hello", "HI")
}

fun JsonElement.mapToJackson(mapper: CBORMapper): JsonNode {
    return when (this) {
        is JsonNull -> NullNode.instance
        is JsonPrimitive -> when {
            isString -> StringNode(content)
            booleanOrNull != null -> BooleanNode.valueOf(boolean)
            longOrNull != null -> LongNode(long)
            doubleOrNull != null -> DoubleNode(double)
            else -> throw SerializationException("Unsupported primitive $this")
        }
        is JsonObject -> {
            val node = mapper.createObjectNode()
            for ((key, element) in this.entries) {
                node.set(key, element.mapToJackson(mapper))
            }
            node
        }
        is JsonArray -> {
            val node = mapper.createArrayNode()
            for (element in this) {
                node.add(element.mapToJackson(mapper))
            }
            node
        }
    }
}

fun JsonNode.mapToKotlinx(): JsonElement {
    return when (this) {
        NullNode.instance -> JsonNull
        is StringNode -> JsonPrimitive(stringValue())
        is BooleanNode -> JsonPrimitive(booleanValue())
        is ShortNode -> JsonPrimitive(shortValue())
        is IntNode -> JsonPrimitive(intValue())
        is LongNode -> JsonPrimitive(longValue())
        is FloatNode -> JsonPrimitive(floatValue())
        is DoubleNode -> JsonPrimitive(doubleValue())
        is ObjectNode -> buildJsonObject {
            for ((property, node) in properties()) {
                put(property, node.mapToKotlinx())
            }
        }
        is ArrayNode  -> buildJsonArray {
            for (value in values()) {
                add(value.mapToKotlinx())
            }
        }
        else -> throw SerializationException("Unsupported primitive $this")
    }
}

val mapper = CBORMapper();
val jacksonTree = jsonObject.mapToJackson(mapper)
val data = mapper.writeValueAsBytes(jacksonTree)
val jacksonIsSoBack = mapper.readTree(data)
val kotlinxIsSoBack = jacksonIsSoBack.mapToKotlinx()

println("Hello, World! ${data.toHexString()} ${kotlinxIsSoBack}")
