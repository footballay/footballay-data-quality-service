package com.footballay.dataquality

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.boot.logging.LoggingSystem
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalManagementPort
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.client.RestTestClient
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Duration
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import ch.qos.logback.classic.Logger as LogbackLogger

/**
 * prod 프로필의 관측 경로를 실제 HTTP로 검증한다.
 *
 * 배포 스크립트는 별도 management 포트의 /actuator/prometheus 응답으로 배포 성공을 판정하고,
 * 운영 로그는 logback-prod.xml의 Loki appender로만 수집된다.
 */
@ActiveProfiles("prod")
@DirtiesContext
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "management.server.port=0",
        "FOOTBALLAY_MONGODB_URI=mongodb://localhost:1/unused",
        "AIVEN_KAFKA_BOOTSTRAP_SERVERS=localhost:1",
        "AIVEN_KAFKA_DQ_USERNAME=test-user",
        "AIVEN_KAFKA_DQ_PASSWORD=test-password",
        "LOKI_USERNAME=loki-user",
        "LOKI_PASSWORD=loki-password",
    ],
)
class ProductionProfileObservabilityIntegrationTest {
    @LocalServerPort
    private var serverPort: Int = 0

    @LocalManagementPort
    private var managementPort: Int = 0

    @Test
    @DisplayName("별도 management 포트에서 Prometheus 응답을 제공한다")
    fun `serves Prometheus metrics on the separate management port`() {
        assertThat(managementPort).isNotEqualTo(serverPort)

        val response =
            RestTestClient
                .bindToServer()
                .baseUrl("http://localhost:$managementPort")
                .build()
                .get()
                .uri("/actuator/prometheus")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String::class.java)
                .returnResult()

        assertThat(response.responseHeaders.contentType.toString()).startsWith("text/plain;version=0.0.4")
        assertThat(response.responseBody).contains("jvm_memory_used_bytes", "process_uptime_seconds")
    }

    @Test
    @DisplayName("Loki appender가 라벨, 인증, 예외 스택을 포함해 로그를 전송한다")
    fun `ships logs with labels credentials and stack traces to Loki`() {
        logger().error("loki-delivery-probe", IllegalStateException("probe-cause"))

        await().atMost(Duration.ofSeconds(15)).untilAsserted {
            assertThat(lokiRequests).anySatisfy { request ->
                assertThat(request.authorization)
                    .isEqualTo("Basic " + Base64.getEncoder().encodeToString("loki-user:loki-password".toByteArray()))
                assertThat(request.body).contains(
                    """"application":"footballay-data-quality-service"""",
                    """"environment":"prod"""",
                    "loki-delivery-probe",
                    "java.lang.IllegalStateException: probe-cause",
                )
            }
        }
    }

    private data class LokiRequest(
        val authorization: String?,
        val body: String,
    )

    companion object {
        private const val LOKI_URL_PROPERTY = "loki.url"
        private val lokiRequests = CopyOnWriteArrayList<LokiRequest>()
        private val loki =
            HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
                createContext("/loki/api/v1/push") { exchange ->
                    lokiRequests +=
                        LokiRequest(
                            authorization = exchange.requestHeaders.getFirst("Authorization"),
                            body = exchange.requestBody.readAllBytes().decodeToString(),
                        )
                    exchange.sendResponseHeaders(204, -1)
                    exchange.close()
                }
                start()
            }

        // Logback은 @DynamicPropertySource가 적용되기 전에 초기화되므로 시스템 속성으로 전달한다.
        init {
            // 캐시된 다른 컨텍스트가 초기화해 둔 Logback 설정이 있으면 prod 설정이 적용되지 않는다.
            LoggingSystem.get(ProductionProfileObservabilityIntegrationTest::class.java.classLoader).cleanUp()
            System.setProperty(LOKI_URL_PROPERTY, "http://localhost:${loki.address.port}/loki/api/v1/push")
        }

        @AfterAll
        @JvmStatic
        fun stopLoki() {
            // Logback 컨텍스트는 JVM 전역이므로 다음 테스트에 Loki 전송이 남지 않게 한다.
            (LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as LogbackLogger).apply {
                getAppender("LOKI").stop()
                detachAppender("LOKI")
            }
            System.clearProperty(LOKI_URL_PROPERTY)
            loki.stop(0)
        }
    }
}
