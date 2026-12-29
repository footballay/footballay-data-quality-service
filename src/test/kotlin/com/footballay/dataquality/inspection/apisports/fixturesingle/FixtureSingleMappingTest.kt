package com.footballay.dataquality.inspection.apisports.fixturesingle

import com.footballay.dataquality.inspection.InspectionSeverity
import com.footballay.dataquality.pipeline.input.DataProvider
import com.footballay.dataquality.pipeline.input.QualityCheckRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.json.JsonTest
import tools.jackson.databind.ObjectMapper

/** 필드가 id 하나인 DTO는 객체만 매핑하고, 객체 자리에 값만 온 응답은 구조 오류로 기록하는지 운영과 같은 mapper로 검증한다. */
@JsonTest
class FixtureSingleMappingTest {
    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Test
    @DisplayName("객체로 온 parameters와 team은 id를 매핑한다")
    fun `maps parameters and teams given as objects`() {
        val root =
            objectMapper.readValue(
                responseJson(parameters = """{"id":"1208397"}""", team = """{"id":12,"name":"team"}"""),
                ApiSportsFixtureSingleRootDto::class.java,
            )

        val response = root.response!!.single()!!
        assertThat(root.parameters!!.id).isEqualTo("1208397")
        assertThat(response.events!!.single()!!.team!!.id).isEqualTo(12)
        assertThat(response.statistics!!.single()!!.team!!.id).isEqualTo(12)
        assertThat(response.players!!.single()!!.team!!.id).isEqualTo(12)
    }

    @ParameterizedTest
    @DisplayName("team 객체 자리에 값만 오면 MAPPING_FAILED로 기록한다")
    @ValueSource(strings = ["12", "0", "\" 12 \"", "\"abc\"", "\"\"", "true", "[]"])
    fun `reports a team that is not an object as a mapping failure`(team: String) {
        assertMappingFailed(responseJson(team = team))
    }

    @ParameterizedTest
    @DisplayName("parameters 객체 자리에 값만 오면 MAPPING_FAILED로 기록한다")
    @ValueSource(strings = ["\"1208397\"", "\"\"", "1208397", "[]"])
    fun `reports parameters that are not an object as a mapping failure`(parameters: String) {
        assertMappingFailed(responseJson(parameters = parameters))
    }

    private fun assertMappingFailed(json: String) {
        val processor = ApiSportsFixtureSingleInspectionProcessor(objectMapper, emptyList(), emptyList())

        val issue = processor.inspect(request(), objectMapper.readTree(json)).single()

        assertThat(issue.inspectionRuleCode.value).isEqualTo("MAPPING_FAILED")
        assertThat(issue.severity).isEqualTo(InspectionSeverity.CRITICAL)
        assertThat(issue.evidence?.values).containsKeys("exceptionType", "message")
    }

    private fun request() =
        QualityCheckRequest(
            provider = DataProvider.API_SPORTS,
            endpointKey = "fixtureSingle",
            parameters = mapOf("fixtureId" to listOf("1208397")),
        )

    private fun responseJson(
        parameters: String = "{}",
        team: String = "{}",
    ): String =
        """
        {"parameters":$parameters,"response":[{
          "events":[{"team":$team}],"statistics":[{"team":$team}],"players":[{"team":$team}]
        }]}
        """.trimIndent()
}
