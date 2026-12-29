package com.footballay.dataquality

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.web.servlet.client.RestTestClient

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["management.endpoints.web.exposure.include=health,info,metrics,prometheus"],
)
@AutoConfigureRestTestClient
class ObservabilityActuatorIntegrationTest {
    @Autowired
    private lateinit var restTestClient: RestTestClient

    @Test
    fun `exposes JVM and Spring metrics through the Prometheus actuator endpoint`() {
        val body =
            restTestClient
                .get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus()
                .is2xxSuccessful()
                .expectBody(String::class.java)
                .returnResult()
                .responseBody

        assertThat(body)
            .contains("jvm_memory_used_bytes", "process_uptime_seconds")
            .doesNotContain("mongodb_")
    }
}
