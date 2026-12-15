package app.integration.vision

import app.IntegrationTestSupport
import app.bottlenote.vision.fixture.VisionTestPhotos
import app.external.decision.DecisionClient
import app.external.decision.fixture.FakeDecisionClient
import app.external.imagereading.fixture.FakeImageReadingClient
import com.fasterxml.jackson.databind.JsonNode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.test.context.TestPropertySource
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * 실제 서블릿 컨테이너로 multipart 한도를 검사한다. MockMvc는 한도를 적용하지 않는다.
 * 한도 값은 운영 application.yml의 spring.servlet.multipart와 같다(파일 5MB, 요청 6MB). 테스트 classpath는 운영 yml을 읽지 않아 여기에 둔다.
 */
@Tag("admin_integration")
@DisplayName("[integration] Admin 라벨 사진 분석 multipart 한도")
@Import(AdminVisionMultipartLimitIntegrationTest.FakeConfiguration::class)
@TestPropertySource(
	properties = [
		"spring.servlet.multipart.max-file-size=5MB",
		"spring.servlet.multipart.max-request-size=6MB"
	]
)
class AdminVisionMultipartLimitIntegrationTest : IntegrationTestSupport() {

	@TestConfiguration(proxyBeanMethods = false)
	class FakeConfiguration {
		@Bean
		@Primary
		fun fakeImageReadingClient(): FakeImageReadingClient = FakeImageReadingClient()

		@Bean
		@Primary
		fun fakeDecisionClient(): DecisionClient = FakeDecisionClient()
	}

	@LocalServerPort
	private var port: Int = 0

	@Autowired
	private lateinit var imageReadingClient: FakeImageReadingClient

	@Test
	@DisplayName("multipart 파일 한도(5MB)를 넘는 사진은 전처리 전에 413 PHOTO_TOO_LARGE로 거절하고 모델을 호출하지 않는다")
	fun overMultipartLimit() {
		imageReadingClient.clear()
		val token = getAccessToken(adminUserTestFactory.persistRootAdmin())

		val response = upload(token, ByteArray(5 * 1024 * 1024 + 1024))

		assertThat(response.statusCode()).isEqualTo(413)
		val body: JsonNode = mapper.readTree(response.body())
		assertThat(body.path("success").asBoolean()).isFalse()
		assertThat(body.path("errors").path(0).path("code").asText()).isEqualTo("PHOTO_TOO_LARGE")
		assertThat(imageReadingClient.callCount()).isZero()
	}

	@Test
	@DisplayName("multipart 한도 안이지만 전처리 한도(4MB)를 넘는 사진은 같은 413 PHOTO_TOO_LARGE로 거절한다")
	fun overPreprocessLimitButWithinMultipartLimit() {
		imageReadingClient.clear()
		val token = getAccessToken(adminUserTestFactory.persistRootAdmin())

		val response = upload(token, VisionTestPhotos.paddedTo(VisionTestPhotos.jpeg(300, 200), 4 * 1024 * 1024 + 1024))

		assertThat(response.statusCode()).isEqualTo(413)
		assertThat(mapper.readTree(response.body()).path("errors").path(0).path("code").asText()).isEqualTo("PHOTO_TOO_LARGE")
		assertThat(imageReadingClient.callCount()).isZero()
	}

	private fun upload(
		token: String,
		photo: ByteArray
	): HttpResponse<String> {
		val boundary = "vision-limit-boundary"
		val body = ByteArrayOutputStream().apply {
			write("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"label.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
			write(photo)
			write("\r\n--$boundary--\r\n".toByteArray())
		}.toByteArray()
		val request = HttpRequest.newBuilder(URI.create("http://localhost:$port/admin/api/v1/vision/analyses"))
			.header("Authorization", "Bearer $token")
			.header("Content-Type", "multipart/form-data; boundary=$boundary")
			.POST(HttpRequest.BodyPublishers.ofByteArray(body))
			.build()
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
	}
}
