package com.footballay.dataquality.kafka

import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.blackbird.BlackbirdModule
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import com.footballay.dataquality.configuration.JacksonCompatibilityConfiguration
import com.footballay.dataquality.pipeline.input.DataProvider
import com.footballay.dataquality.pipeline.input.QualityParameter
import com.footballay.dataquality.pipeline.input.RawCollectedEvent
import com.footballay.dataquality.pipeline.result.QualityMaxSeverity
import com.footballay.dataquality.pipeline.result.QualityResultEvent
import com.footballay.dataquality.pipeline.result.QualityResultSource
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.json.JsonTest
import org.springframework.context.annotation.Import
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import com.fasterxml.jackson.databind.ObjectMapper as Jackson2ObjectMapper

/**
 * Jackson 2를 쓰는 Core와 Jackson 3을 쓰는 이 서비스가 주고받는 Kafka 메시지의 JSON 계약을 고정한다.
 *
 * 기대 JSON은 Spring Boot 3.5.16 / Jackson 2로 만든 이 서비스의 실제 출력이다.
 * objectMapper는 운영과 같은 자동 구성 mapper이고, coreObjectMapper는 Core의 JacksonConfig와 같은 구성이다.
 */
@JsonTest
@Import(JacksonCompatibilityConfiguration::class)
class CoreKafkaMessageCompatibilityTest {
    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val coreObjectMapper: Jackson2ObjectMapper =
        Jackson2ObjectMapper()
            .registerModule(KotlinModule.Builder().enable(KotlinFeature.StrictNullChecks).build())
            .registerModule(BlackbirdModule())
            .registerModule(JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    @ParameterizedTest
    @DisplayName("결과 이벤트의 날짜, 숫자, 문자열, 필드 순서가 Boot 3.5 출력과 같다")
    @ValueSource(
        strings = [
            "2026-07-12T00:00:00Z",
            "2026-07-12T00:00:00.100Z",
            "2026-07-12T00:00:00.123456Z",
            "2026-07-12T00:00:00.123456789Z",
        ],
    )
    fun `writes the quality result event exactly as Spring Boot 3_5 did`(checkedAt: String) {
        assertThat(objectMapper.writeValueAsString(resultEvent(checkedAt = Instant.parse(checkedAt))))
            .isEqualTo(resultJson(checkedAt = checkedAt))
    }

    @ParameterizedTest
    @DisplayName("결과 이벤트의 enum은 이름 문자열로 쓴다")
    @EnumSource(QualityMaxSeverity::class)
    fun `writes every severity as its enum name`(severity: QualityMaxSeverity) {
        assertThat(objectMapper.writeValueAsString(resultEvent(maxSeverity = severity)))
            .isEqualTo(resultJson(maxSeverity = severity.name))
    }

    @Test
    @DisplayName("Core의 Jackson 2 mapper가 결과 이벤트를 읽는다")
    fun `Core Jackson 2 mapper reads the quality result event`() {
        val event = resultEvent(checkedAt = Instant.parse("2026-07-12T00:00:00.123456789Z"))

        val read = coreObjectMapper.readValue(objectMapper.writeValueAsString(event), QualityResultEvent::class.java)

        assertThat(read).isEqualTo(event)
    }

    @ParameterizedTest
    @DisplayName("Core의 Jackson 2 mapper가 쓴 수집 이벤트를 읽는다")
    @ValueSource(strings = ["2026-07-03T03:00:00Z", "2026-07-03T03:00:00.120Z", "2026-07-03T03:00:00.123456789Z"])
    fun `reads the raw collected event written by Core Jackson 2 mapper`(collectedAt: String) {
        val event = rawEvent(collectedAt = Instant.parse(collectedAt))

        val payload = coreObjectMapper.writeValueAsString(event)

        assertThat(payload).isEqualTo(rawJson(collectedAt = "\"$collectedAt\""))
        assertThat(objectMapper.readValue(payload, RawCollectedEvent::class.java)).isEqualTo(event)
    }

    @ParameterizedTest
    @DisplayName("Boot 3.5에서 받아들이던 수집 시각 표현을 같은 시각으로 읽는다")
    @CsvSource(
        "'\"2026-07-03T12:00:00+09:00\"', 2026-07-03T03:00:00Z",
        "1783047600, 2026-07-03T03:00:00Z",
        "1783047600.123456789, 2026-07-03T03:00:00.123456789Z",
    )
    fun `reads alternative instant representations`(wireValue: String, expected: Instant) {
        assertThat(objectMapper.readValue(rawJson(collectedAt = wireValue), RawCollectedEvent::class.java).collectedAt)
            .isEqualTo(expected)
    }

    @Test
    @DisplayName("Core가 추가할 수 있는 모르는 필드를 최상위와 중첩 객체에서 모두 무시한다")
    fun `ignores unknown fields at every level`() {
        val payload =
            rawJson()
                .replaceFirst("{", """{"schemaVersion":2,"extra":{"nested":[1,null]},""")
                .replaceFirst("""{"name"""", """{"unit":null,"name"""")

        assertThat(objectMapper.readValue(payload, RawCollectedEvent::class.java)).isEqualTo(rawEvent())
    }

    @ParameterizedTest
    @DisplayName("필수 필드의 null과 누락은 Boot 3.5와 같이 거부한다")
    @CsvSource(
        delimiter = '|',
        value = [
            """"canonicalHash":"hash", | "canonicalHash":null,""",
            """"collectedAt":"2026-07-03T03:00:00Z" | "collectedAt":null""",
            """"value":"1208397" | "value":null""",
            """"canonicalHash":"hash", | ''""",
        ],
    )
    fun `rejects null and missing required fields`(field: String, replacement: String) {
        val payload = rawJson().replace(field, replacement)

        assertThat(payload).isNotEqualTo(rawJson())
        assertThatThrownBy { objectMapper.readValue(payload, RawCollectedEvent::class.java) }
            .isInstanceOf(JacksonException::class.java)
    }

    @Test
    @DisplayName("지원하지 않는 provider enum 값은 거부한다")
    fun `rejects an unknown provider`() {
        assertThatThrownBy {
            objectMapper.readValue(rawJson().replace("API_SPORTS", "SPORTMONKS"), RawCollectedEvent::class.java)
        }.isInstanceOf(JacksonException::class.java)
    }

    @Test
    @DisplayName("Jackson 3 기본값과 달리 문서 뒤에 남은 토큰을 Boot 3.5처럼 허용한다")
    fun `accepts trailing tokens as Spring Boot 3_5 did`() {
        assertThat(objectMapper.readValue(rawJson() + " {}", RawCollectedEvent::class.java)).isEqualTo(rawEvent())
    }

    private fun resultEvent(
        checkedAt: Instant = Instant.parse("2026-07-12T00:00:00Z"),
        maxSeverity: QualityMaxSeverity = QualityMaxSeverity.WARN,
    ) = QualityResultEvent(
        resultId = "01JZKT4NBQ9E2R4Y5A0K7J6F3M",
        rawEventId = RAW_EVENT_ID,
        source =
            QualityResultSource(
                provider = DataProvider.API_SPORTS,
                endpointKey = "fixtureSingle",
                parameters = listOf(QualityParameter("fixtureId", "1208397"), QualityParameter("이름", "a/\"b\"")),
            ),
        hasIssue = true,
        issueCount = Int.MAX_VALUE,
        maxSeverity = maxSeverity,
        checkedAt = checkedAt,
        rawJsonObjectKey = "data-quality/raw/sample.json.gz",
    )

    private fun resultJson(
        checkedAt: String = "2026-07-12T00:00:00Z",
        maxSeverity: String = "WARN",
    ) = """{"resultId":"01JZKT4NBQ9E2R4Y5A0K7J6F3M","rawEventId":"$RAW_EVENT_ID",""" +
        """"source":{"provider":"API_SPORTS","endpointKey":"fixtureSingle",""" +
        """"parameters":[{"name":"fixtureId","value":"1208397"},{"name":"이름","value":"a/\"b\""}]},""" +
        """"hasIssue":true,"issueCount":2147483647,"maxSeverity":"$maxSeverity","checkedAt":"$checkedAt",""" +
        """"rawJsonObjectKey":"data-quality/raw/sample.json.gz"}"""

    private fun rawEvent(collectedAt: Instant = Instant.parse("2026-07-03T03:00:00Z")) =
        RawCollectedEvent(
            rawEventId = RAW_EVENT_ID,
            provider = DataProvider.API_SPORTS,
            endpointKey = "fixtureSingle",
            parameters = listOf(QualityParameter("fixtureId", "1208397")),
            canonicalHash = "hash",
            rawJsonObjectKey = "data-quality/raw/sample.json.gz",
            collectedAt = collectedAt,
        )

    private fun rawJson(collectedAt: String = "\"2026-07-03T03:00:00Z\"") =
        """{"rawEventId":"$RAW_EVENT_ID","provider":"API_SPORTS","endpointKey":"fixtureSingle",""" +
            """"parameters":[{"name":"fixtureId","value":"1208397"}],"canonicalHash":"hash",""" +
            """"rawJsonObjectKey":"data-quality/raw/sample.json.gz","collectedAt":$collectedAt}"""

    private companion object {
        const val RAW_EVENT_ID = "01JZK8T9CJ4S9ZZ9G0E0D7YQ9M"
    }
}
