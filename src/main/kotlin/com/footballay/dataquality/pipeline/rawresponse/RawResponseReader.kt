package com.footballay.dataquality.pipeline.rawresponse

import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.JsonNodeFactory

fun interface RawResponseReader {
    fun read(rawJsonObjectKey: String): JsonNode
}

class NoopRawResponseReader : RawResponseReader {
    override fun read(rawJsonObjectKey: String): JsonNode = JsonNodeFactory.instance.objectNode()
}
