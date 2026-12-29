package com.footballay.dataquality.configuration

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.cfg.ConstructorDetector

/**
 * raw JSON을 DTO로 매핑할 때 객체를 만드는 방식을 Jackson 2와 같게 유지한다.
 *
 * 모든 필드에 기본값이 있는 Kotlin DTO에는 기본 생성자가 있다. Jackson 3은 그래도 인자 있는 생성자를 고르므로,
 * 필드가 하나인 DTO 자리에 `"team": 12` 같은 값이 오면 매핑이 실패하고 그 응답의 검사가 모두 중단된다.
 *
 * 두 설정은 함께 있어야 한다. 기본 생성자로 만든 뒤 val 필드에 값을 넣으므로,
 * ALLOW_FINAL_FIELDS_AS_MUTATORS가 없으면 정상 JSON을 읽어도 필드가 채워지지 않는다.
 */
@Configuration
class JacksonCompatibilityConfiguration {
    @Bean
    fun jackson2CreatorCompatibilityCustomizer(): JsonMapperBuilderCustomizer =
        JsonMapperBuilderCustomizer { builder ->
            builder
                .constructorDetector(ConstructorDetector.DEFAULT.withAllowImplicitWithDefaultConstructor(false))
                .enable(MapperFeature.ALLOW_FINAL_FIELDS_AS_MUTATORS)
        }
}
