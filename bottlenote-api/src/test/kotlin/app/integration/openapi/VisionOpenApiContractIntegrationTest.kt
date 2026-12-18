package app.integration.openapi

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.core.io.ClassPathResource

@Tag("admin_integration")
@DisplayName("[integration] 라벨 사진 분석 OpenAPI 계약")
class VisionOpenApiContractIntegrationTest : OpenApiSpecTestSupport() {

	@Test
	@DisplayName("분석 엔드포인트 10개가 라벨 사진 분석 태그와 토큰 요구를 함께 문서에 싣는다")
	fun documentsEveryEndpointWithTagAndBearer() {
		val operations = operationsOf(fetchSpec()).filter { it.path.startsWith("/v1/vision/") }

		assertThat(operations.map { it.endpoint() }).containsExactlyInAnyOrder(
			"POST /v1/vision/analyses",
			"GET /v1/vision/analyses",
			"GET /v1/vision/analyses/{analysisId}",
			"GET /v1/vision/analyses/{analysisId}/llm-calls",
			"PUT /v1/vision/analyses/{analysisId}/verification",
			"DELETE /v1/vision/analyses/{analysisId}/verification",
			"DELETE /v1/vision/analyses/{analysisId}",
			"POST /v1/vision/registration-requests",
			"GET /v1/vision/registration-requests",
			"GET /v1/vision/registration-requests/{registrationId}"
		)
		assertThat(operations).allSatisfy { operation ->
			assertThat(operation.tags()).containsExactly("라벨 사진 분석")
			assertThat(operation.security().any { it.has("bearerAuth") }).isTrue()
			assertThat(operation.summary()).isNotBlank()
		}
	}

	@Test
	@DisplayName("흡수 당시 baseline 대비 새로 생긴 경로와 스키마는 명시한 목록과 같다")
	fun newPathsAndSchemasMatchExplicitList() {
		val spec = fetchSpec()
		val baseline = mapper.readTree(ClassPathResource("baseline/admin-openapi-main.json").inputStream)

		val newPaths = names(spec.path("paths")) - names(baseline.path("paths")).toSet()
		val newSchemas = names(spec.at("/components/schemas")) - names(baseline.at("/components/schemas")).toSet()

		assertThat(newPaths).containsExactlyInAnyOrder(
			"/v1/vision/analyses",
			"/v1/vision/analyses/{analysisId}",
			"/v1/vision/analyses/{analysisId}/llm-calls",
			"/v1/vision/analyses/{analysisId}/verification",
			"/v1/vision/registration-requests",
			"/v1/vision/registration-requests/{registrationId}"
		)
		assertThat(newSchemas).containsExactlyInAnyOrder(
			"AdminVisionAlcoholItem",
			"AdminVisionAnalysisDetailResponse",
			"AdminVisionAnalysisListItem",
			"AdminVisionAnalysisResponse",
			"AdminVisionLabelItem",
			"AdminVisionRegistrationCreateRequest",
			"AdminVisionRegistrationResponse",
			"AdminVisionStageItem",
			"AdminVisionLlmCallItem",
			"AdminVisionVerificationItem",
			"AdminVisionVerificationRequest"
		)
	}

	@Test
	@DisplayName("분석 엔드포인트는 photo part 하나를 받는 multipart 요청이고 응답에 결과 종류와 주류, 단계 시간을 싣는다")
	fun documentsAnalyzeRequestAndResponse() {
		val spec = fetchSpec()
		val operation = operation(spec, "POST /v1/vision/analyses")

		assertThat(operation.definition.at("/requestBody/required").asBoolean()).isTrue()
		val multipart = operation.definition.at("/requestBody/content/multipart~1form-data/schema")
		assertThat(multipart.isMissingNode).isFalse()
		val schema = referencedSchema(spec, multipart)
		assertThat(propertyNamesOf(schema)).containsExactly("photo")
		assertThat(schema.at("/properties/photo/type").asText()).isEqualTo("string")
		assertThat(schema.at("/properties/photo/format").asText()).isEqualTo("binary")
		assertThat(schema.path("required").map { it.asText() }).containsExactly("photo")
		assertThat(operation.hasEmptyDataSchema()).isFalse()
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAnalysisResponse")))
			.contains("analysisId", "outcome", "alcohol", "candidates", "label", "stages", "elapsedMs")
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAlcoholItem")))
			.containsExactlyInAnyOrder("alcoholId", "korName", "engName")
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionStageItem")))
			.containsExactlyInAnyOrder("stage", "outcome", "elapsedMs")
	}

	@Test
	@DisplayName("분석 기록 상세는 사진 URL을, 목록은 검색 조건과 page, size를 문서에 싣는다")
	fun documentsDetailPhotoUrlAndListPaging() {
		val spec = fetchSpec()

		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAnalysisDetailResponse"))).contains("photoUrl", "stages", "label")
		val list = operation(spec, "GET /v1/vision/analyses")
		assertThat(list.definition.path("parameters").map { it.path("name").asText() })
			.containsExactlyInAnyOrder("keyword", "outcome", "page", "size")
		val requests = operation(spec, "GET /v1/vision/registration-requests")
		assertThat(requests.definition.path("parameters").map { it.path("name").asText() })
			.containsExactlyInAnyOrder("keyword", "page", "size")
		val requestSchema = operation(spec, "POST /v1/vision/registration-requests").definition.at("/requestBody/content/application~1json/schema")
		assertThat(propertyNamesOf(referencedSchema(spec, requestSchema))).containsExactly("analysisId")
	}

	@Test
	@DisplayName("분석 엔드포인트는 413·415·422·429·502·503과 400 응답을 ErrorResponse로 선언한다")
	fun documentsAnalyzeErrorResponses() {
		val responses = operation(fetchSpec(), "POST /v1/vision/analyses").definition.path("responses")

		listOf("400", "413", "415", "422", "429", "502", "503").forEach { status ->
			assertThat(responses.has(status)).describedAs(status).isTrue()
			assertThat(responses.at("/$status/content/application~1json/schema/\$ref").asText())
				.describedAs(status)
				.endsWith("/ErrorResponse")
		}
	}

	@Test
	@DisplayName("삭제 설명은 객체 정리에 실패해도 분석 기록의 삭제가 확정된다고 적는다")
	fun documentsDeleteSemantics() {
		val description = operation(fetchSpec(), "DELETE /v1/vision/analyses/{analysisId}").definition.path("description").asText()

		assertThat(description).contains("객체 정리에 실패해도 분석 기록의 삭제는 확정됩니다")
	}

	private fun names(node: com.fasterxml.jackson.databind.JsonNode): List<String> = node.properties().map { it.key }
}
