package com.footballay.dataquality.inspection.apisports.fixturesingle

import com.footballay.dataquality.configuration.JacksonCompatibilityConfiguration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.json.JsonTest
import org.springframework.context.annotation.Import
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper

/** 운영과 같은 구성의 mapper가 Boot 3.5 / Jackson 2와 같은 응답을 매핑하고 같은 응답을 거부하는지 고정한다. */
@JsonTest
@Import(JacksonCompatibilityConfiguration::class)
class FixtureSingleMappingCompatibilityTest {
    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @ParameterizedTest
    @DisplayName("팀은 객체로 와도, id 값만 와도 매핑한다")
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '\'',
        value = [
            """{"id":12,"name":"team"} | 12""",
            """{"id":null} | """,
            """{} | """,
            """12 | 12""",
            """0 | 0""",
            """-1 | -1""",
            """" 12 " | 12""",
        ],
    )
    fun `maps a team given as an object or as a bare id`(team: String, expectedId: Long?) {
        val response = read(team = team).response!!.single()!!

        assertThat(response.events!!.single()!!.team!!.id).isEqualTo(expectedId)
        assertThat(response.statistics!!.single()!!.team!!.id).isEqualTo(expectedId)
        assertThat(response.players!!.single()!!.team!!.id).isEqualTo(expectedId)
    }

    @ParameterizedTest
    @DisplayName("parameters는 객체로 와도, 문자열만 와도 매핑한다")
    @CsvSource(
        delimiter = '|',
        quoteCharacter = '\'',
        value = [
            """{"id":"1208397"} | 1208397""",
            """"abc" | abc""",
            """"" | ''""",
        ],
    )
    fun `maps parameters given as an object or as a bare string`(parameters: String, expectedId: String) {
        assertThat(read(parameters = parameters).parameters!!.id).isEqualTo(expectedId)
    }

    @ParameterizedTest
    @DisplayName("id로 읽을 수 없는 팀 값은 Boot 3.5와 같이 거부한다")
    @ValueSource(strings = ["\"abc\"", "\"\"", "1.5", "true", "[]", "[1]"])
    fun `rejects team values that cannot be an id`(team: String) {
        assertThatThrownBy { read(team = team) }.isInstanceOf(JacksonException::class.java)
    }

    private fun read(
        parameters: String = "{}",
        team: String = "{}",
    ): ApiSportsFixtureSingleRootDto =
        objectMapper.readValue(
            """
            {"parameters":$parameters,"response":[{
              "events":[{"team":$team}],"statistics":[{"team":$team}],"players":[{"team":$team}]
            }]}
            """.trimIndent(),
            ApiSportsFixtureSingleRootDto::class.java,
        )
}
