package app.integration.openapi

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("admin_integration")
@DisplayName("[integration] 라벨 사진 분석 OpenAPI 계약")
class VisionOpenApiContractIntegrationTest : OpenApiSpecTestSupport() {

	@Test
	@DisplayName("분석 엔드포인트 7개가 라벨 사진 분석 태그와 토큰 요구를 함께 문서에 싣는다")
	fun documentsEveryEndpointWithTagAndBearer() {
		val operations = operationsOf(fetchSpec()).filter { it.path.startsWith("/v1/vision/") }

		assertThat(operations.map { it.endpoint() }).containsExactlyInAnyOrder(
			"POST /v1/vision/analyses",
			"GET /v1/vision/analyses",
			"GET /v1/vision/analyses/{analysisId}",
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
	@DisplayName("분석 엔드포인트는 photo part 하나를 받는 multipart 요청이고 응답에 결과 종류와 주류, 단계 시간을 싣는다")
	fun documentsAnalyzeRequestAndResponse() {
		val spec = fetchSpec()
		val operation = operation(spec, "POST /v1/vision/analyses")

		val multipart = operation.definition.at("/requestBody/content/multipart~1form-data/schema")
		assertThat(multipart.isMissingNode).isFalse()
		val schema = referencedSchema(spec, multipart)
		assertThat(propertyNamesOf(schema)).containsExactly("photo")
		assertThat(operation.hasEmptyDataSchema()).isFalse()
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAnalysisResponse")))
			.contains("analysisId", "outcome", "alcohol", "candidates", "label", "stages", "elapsedMs")
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAlcoholItem")))
			.containsExactlyInAnyOrder("alcoholId", "korName", "engName")
		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionStageItem")))
			.containsExactlyInAnyOrder("stage", "outcome", "elapsedMs")
	}

	@Test
	@DisplayName("분석 기록 상세는 사진 URL을, 목록은 page와 size를 문서에 싣는다")
	fun documentsDetailPhotoUrlAndListPaging() {
		val spec = fetchSpec()

		assertThat(propertyNamesOf(spec.at("/components/schemas/AdminVisionAnalysisDetailResponse"))).contains("photoUrl", "stages", "label")
		val list = operation(spec, "GET /v1/vision/analyses")
		assertThat(list.definition.path("parameters").map { it.path("name").asText() }).contains("page", "size")
		val requestSchema = operation(spec, "POST /v1/vision/registration-requests").definition.at("/requestBody/content/application~1json/schema")
		assertThat(propertyNamesOf(referencedSchema(spec, requestSchema))).containsExactly("analysisId")
	}
}
