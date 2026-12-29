package com.footballay.dataquality.pipeline.rawresponse

import org.springframework.core.io.Resource
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.zip.GZIPInputStream

class MockDataRawResponseReader(
    private val objectMapper: ObjectMapper,
    private val resource: Resource,
) : RawResponseReader {
    override fun read(rawJsonObjectKey: String): JsonNode =
        resource.inputStream.use { input ->
            GZIPInputStream(input).use(objectMapper::readTree)
        }
}
