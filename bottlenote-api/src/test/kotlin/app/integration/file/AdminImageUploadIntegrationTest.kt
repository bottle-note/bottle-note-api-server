package app.integration.file

import app.IntegrationTestSupport
import app.bottlenote.operation.utils.TestContainersConfig
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.GetObjectRequest
import software.amazon.awssdk.services.s3.model.HeadObjectRequest
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URI
import java.nio.charset.StandardCharsets

@Tag("admin_integration")
@DisplayName("[integration] Admin Image Upload API 통합 테스트")
class AdminImageUploadIntegrationTest : IntegrationTestSupport() {
	@Autowired
	private lateinit var s3Client: S3Client

	private lateinit var accessToken: String

	@BeforeEach
	fun setUp() {
		val admin = adminUserTestFactory.persistRootAdmin()
		accessToken = getAccessToken(admin)
	}

	@Nested
	@DisplayName("PreSigned URL 생성 API")
	inner class GetPreSignUrlTest {
		@Test
		@DisplayName("PreSigned URL을 생성할 수 있다")
		fun getPreSignUrl() {
			// when & then
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/test")
					.param("uploadSize", "1")
			).hasStatusOk()
				.bodyJson()
				.extractingPath("$.success")
				.isEqualTo(true)
		}

		@Test
		@DisplayName("여러 개의 PreSigned URL을 생성할 수 있다")
		fun getMultiplePreSignUrls() {
			// when & then
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/test")
					.param("uploadSize", "3")
			).hasStatusOk()
				.bodyJson()
				.extractingPath("$.data.uploadSize")
				.isEqualTo(3)
		}

		@Test
		@DisplayName("응답에 필요한 정보가 포함되어 있다")
		fun responseContainsRequiredFields() {
			// when
			val result =
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/test")
					.param("uploadSize", "2")
					.exchange()

			// then
			assertThat(result)
				.hasStatusOk()
				.bodyJson()
				.extractingPath("$.data.bucketName")
				.isNotNull()

			assertThat(result)
				.bodyJson()
				.extractingPath("$.data.expiryTime")
				.isEqualTo(5)

			assertThat(result)
				.bodyJson()
				.extractingPath("$.data.imageUploadInfo")
				.isNotNull()
		}

		@Test
		@DisplayName("생성된 URL 정보가 올바른 형식이다")
		fun urlFormatIsCorrect() {
			// when
			val result =
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/test")
					.param("uploadSize", "1")
					.exchange()

			val response = parseResponse(result)

			@Suppress("UNCHECKED_CAST")
			val data = response.data as Map<String, Any>

			@Suppress("UNCHECKED_CAST")
			val imageUploadInfo = data["imageUploadInfo"] as List<Map<String, Any>>

			// then
			val firstItem = imageUploadInfo[0]
			assertThat(firstItem["order"]).isEqualTo(1)
			assertThat(firstItem["viewUrl"] as String).contains("admin/test")
			assertThat(firstItem["uploadUrl"] as String).isNotEmpty()

			log.info("viewUrl = {}", firstItem["viewUrl"])
			log.info("uploadUrl = {}", firstItem["uploadUrl"])
		}

		@Test
		@DisplayName("인증 없이 요청하면 실패한다")
		fun getPreSignUrlWithoutAuth() {
			// when & then
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.param("rootPath", "admin/test")
					.param("uploadSize", "1")
			).hasStatus4xxClientError()
		}
	}

	@Nested
	@DisplayName("PreSigned URL 요청 검증")
	inner class GetPreSignUrlValidationTest {
		@Test
		@DisplayName("uploadSize가 상한을 넘을 때 400과 INVALID_UPLOAD_SIZE를 반환한다")
		fun uploadSizeOverMax() {
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/test")
					.param("uploadSize", "51")
			).hasStatus(HttpStatus.BAD_REQUEST)
				.bodyJson()
				.extractingPath("$.errors[0].code")
				.isEqualTo("INVALID_UPLOAD_SIZE")
		}

		@Test
		@DisplayName("rootPath가 없을 때 400과 INVALID_ROOT_PATH를 반환한다")
		fun rootPathMissing() {
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("uploadSize", "1")
			).hasStatus(HttpStatus.BAD_REQUEST)
				.bodyJson()
				.extractingPath("$.errors[0].code")
				.isEqualTo("INVALID_ROOT_PATH")
		}

		@Test
		@DisplayName("rootPath에 허용하지 않은 문자가 있을 때 400과 INVALID_ROOT_PATH를 반환한다")
		fun rootPathWithInvalidCharacter() {
			assertThat(
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/../test")
					.param("uploadSize", "1")
			).hasStatus(HttpStatus.BAD_REQUEST)
				.bodyJson()
				.extractingPath("$.errors[0].code")
				.isEqualTo("INVALID_ROOT_PATH")
		}
	}

	@Nested
	@DisplayName("PreSigned URL 업로드 시나리오")
	inner class UploadScenarioTest {
		@Test
		@DisplayName("PreSigned URL로 파일을 업로드하고 S3에서 확인할 수 있다")
		fun uploadAndVerifyFile() {
			// given: PreSigned URL 발급
			val result =
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/upload-test")
					.param("uploadSize", "1")
					.exchange()

			val response = parseResponse(result)

			@Suppress("UNCHECKED_CAST")
			val data = response.data as Map<String, Any>

			@Suppress("UNCHECKED_CAST")
			val imageUploadInfo = data["imageUploadInfo"] as List<Map<String, Any>>
			val uploadUrl = imageUploadInfo[0]["uploadUrl"] as String
			val viewUrl = imageUploadInfo[0]["viewUrl"] as String

			// viewUrl에서 S3 key 추출 (cloudFrontUrl 이후 부분)
			val s3Key = viewUrl.substringAfter("fake-cloudfront.net/")

			log.info("uploadUrl = {}", uploadUrl)
			log.info("s3Key = {}", s3Key)

			// when: PreSigned URL로 파일 업로드
			val testContent = "test image content"
			val responseCode = uploadToPreSignedUrl(uploadUrl, testContent)

			// then: 업로드 성공 확인
			assertThat(responseCode).isEqualTo(200)

			// then: S3에서 파일 존재 확인
			val bucketName = TestContainersConfig.getTestBucket()
			s3Client.headObject(
				HeadObjectRequest
					.builder()
					.bucket(bucketName)
					.key(s3Key)
					.build()
			)

			// then: 업로드된 내용 확인
			val content =
				s3Client
					.getObject(
						GetObjectRequest
							.builder()
							.bucket(bucketName)
							.key(s3Key)
							.build()
					)
					.bufferedReader(StandardCharsets.UTF_8)
					.use { it.readText() }
			assertThat(content).isEqualTo(testContent)

			log.info("업로드된 파일 내용 확인 완료: {}", content)
		}

		@Test
		@DisplayName("여러 파일을 업로드하고 모두 S3에서 확인할 수 있다")
		fun uploadMultipleFilesAndVerify() {
			// given: PreSigned URL 3개 발급
			val result =
				mockMvcTester
					.get()
					.uri("/v1/s3/presign-url")
					.header("Authorization", "Bearer $accessToken")
					.param("rootPath", "admin/multi-upload")
					.param("uploadSize", "3")
					.exchange()

			val response = parseResponse(result)

			@Suppress("UNCHECKED_CAST")
			val data = response.data as Map<String, Any>

			@Suppress("UNCHECKED_CAST")
			val imageUploadInfo = data["imageUploadInfo"] as List<Map<String, Any>>

			// when: 3개 파일 모두 업로드
			val uploadResults =
				imageUploadInfo.mapIndexed { index, info ->
					val uploadUrl = info["uploadUrl"] as String
					val viewUrl = info["viewUrl"] as String
					val s3Key = viewUrl.substringAfter("fake-cloudfront.net/")
					val content = "content-$index"
					val responseCode = uploadToPreSignedUrl(uploadUrl, content)
					Triple(s3Key, content, responseCode)
				}

			// then: 모든 업로드 성공 확인
			val bucketName = TestContainersConfig.getTestBucket()
			uploadResults.forEach { (s3Key, expectedContent, responseCode) ->
				assertThat(responseCode).isEqualTo(200)
				s3Client.headObject(
					HeadObjectRequest
						.builder()
						.bucket(bucketName)
						.key(s3Key)
						.build()
				)

				val actualContent =
					s3Client
						.getObject(
							GetObjectRequest
								.builder()
								.bucket(bucketName)
								.key(s3Key)
								.build()
						)
						.bufferedReader(StandardCharsets.UTF_8)
						.use { it.readText() }
				assertThat(actualContent).isEqualTo(expectedContent)
			}

			log.info("3개 파일 업로드 및 검증 완료")
		}

		private fun uploadToPreSignedUrl(
			preSignedUrl: String,
			content: String
		): Int {
			val url = URI(preSignedUrl).toURL()
			val connection = url.openConnection() as HttpURLConnection
			return try {
				connection.doOutput = true
				connection.requestMethod = "PUT"
				connection.setRequestProperty("Content-Type", "image/jpeg")

				OutputStreamWriter(connection.outputStream).use { writer ->
					writer.write(content)
				}

				connection.responseCode
			} finally {
				connection.disconnect()
			}
		}
	}
}
