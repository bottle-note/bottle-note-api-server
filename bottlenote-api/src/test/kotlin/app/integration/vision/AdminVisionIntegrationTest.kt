package app.integration.vision

import app.IntegrationTestSupport
import app.bottlenote.alcohols.domain.Alcohol
import app.bottlenote.alcohols.fixture.AlcoholTestFactory
import app.bottlenote.user.domain.AdminUser
import app.bottlenote.user.fixture.UserTestFactory
import app.bottlenote.vision.domain.NormalizedPhoto
import app.bottlenote.vision.domain.VisionAnalysis
import app.bottlenote.vision.domain.VisionAnalysisRepository
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage
import app.bottlenote.vision.fixture.VisionTestPhotos
import app.bottlenote.vision.repository.JpaVisionAnalysisRepository
import app.external.decision.DecisionClient
import app.external.decision.fixture.FakeDecisionClient
import app.external.imagereading.dto.response.ImageReadingFailureType
import app.external.imagereading.fixture.FakeImageReadingClient
import com.fasterxml.jackson.databind.JsonNode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.assertj.MvcTestResult
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import java.time.Duration
import java.util.Optional

/**
 * 라벨 사진 분석 Admin API 통합 테스트. 외부 모델(판독·사진 판정)과 사진 저장소만 Fake로 바꾸고 나머지는 운영 빈을 쓴다.
 */
@Tag("admin_integration")
@DisplayName("[integration] Admin 라벨 사진 분석 API 통합 테스트")
@Import(AdminVisionIntegrationTest.VisionFakeConfiguration::class)
class AdminVisionIntegrationTest : IntegrationTestSupport() {

	@TestConfiguration(proxyBeanMethods = false)
	class VisionFakeConfiguration {
		@Bean
		@Primary
		fun fakeImageReadingClient(): FakeImageReadingClient = FakeImageReadingClient()

		@Bean
		@Primary
		fun fakeDecisionClient(): DecisionClient = FakeDecisionClient()

		@Bean
		@Primary
		fun inMemoryVisionPhotoStorage(): SwitchablePhotoStorage = SwitchablePhotoStorage()

		@Bean
		@Primary
		fun switchableAnalysisRepository(delegate: JpaVisionAnalysisRepository): SwitchableAnalysisRepository = SwitchableAnalysisRepository(delegate)
	}

	// 실제 JPA 저장소에 위임하고, 켜면 저장만 실패시켜 HTTP 경로에서 기록 실패를 재현한다
	class SwitchableAnalysisRepository(
		private val delegate: VisionAnalysisRepository
	) : VisionAnalysisRepository by delegate {
		@Volatile
		var failOnSave = false

		override fun save(analysis: VisionAnalysis): VisionAnalysis {
			if (failOnSave) {
				throw DataAccessResourceFailureException("분석 기록 저장 실패를 주입했습니다")
			}
			return delegate.save(analysis)
		}
	}

	// 컨텍스트를 공유하므로 저장 실패를 테스트 안에서 켜고 끌 수 있게 한다
	class SwitchablePhotoStorage : InMemoryVisionPhotoStorage() {
		@Volatile
		var storing = true

		override fun store(photo: NormalizedPhoto): Optional<String> = if (storing) super.store(photo) else Optional.empty()
	}

	@Autowired
	private lateinit var imageReadingClient: FakeImageReadingClient

	@Autowired
	private lateinit var photoStorage: SwitchablePhotoStorage

	@Autowired
	private lateinit var analysisRepository: SwitchableAnalysisRepository

	@Autowired
	private lateinit var alcoholTestFactory: AlcoholTestFactory

	@Autowired
	private lateinit var userTestFactory: UserTestFactory

	@Autowired
	private lateinit var redisTemplate: StringRedisTemplate

	@Autowired
	private lateinit var jdbcTemplate: JdbcTemplate

	private lateinit var admin: AdminUser
	private lateinit var accessToken: String
	private var storedAtStart = 0

	@BeforeEach
	fun setUp() {
		// 판독 캐시와 한도 카운터가 다른 테스트로 넘어가지 않게 지운다
		photoStorage.storing = true
		storedAtStart = photoStorage.count()
		analysisRepository.failOnSave = false
		redisTemplate.keys("bn:vision:*").takeIf { it.isNotEmpty() }?.let { redisTemplate.delete(it) }
		imageReadingClient.clear()
		admin = adminUserTestFactory.persistRootAdmin()
		accessToken = getAccessToken(admin)
	}

	@Nested
	@DisplayName("사진 분석 API")
	inner class Analyze {

		@Test
		@DisplayName("주류를 확정하면 분석 ID와 주류 이름, 라벨 값, 단계별 소요 시간을 200으로 응답한다")
		fun matched() {
			val alcohol = persistGlenAllachie()
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)

			val result = analyze()

			assertThat(result).hasStatusOk()
			val data = json(result).path("data")
			assertThat(data.path("outcome").asText()).isEqualTo("MATCHED")
			assertThat(data.path("analysisId").asLong()).isPositive()
			assertThat(data.path("alcohol").path("alcoholId").asLong()).isEqualTo(alcohol.id)
			assertThat(data.path("alcohol").path("engName").asText()).isEqualTo("GlenAllachie 8yo")
			assertThat(data.path("label").path("englishName").asText()).isEqualTo("GlenAllachie 8yo")
			assertThat(data.path("stages").size()).isPositive()
			assertThat(data.path("stages").map { it.path("stage").asText() }).contains("PREPROCESS", "LABEL_READING")
			assertThat(data.path("stages").all { it.has("elapsedMs") }).isTrue()
			assertThat(data.path("candidates").size()).isZero()
		}

		@Test
		@DisplayName("확정한 분석은 POST와 목록, 상세가 같은 확정 주류를 담고 후보는 모두 비어 있다")
		fun matchedIsConsistentAcrossReads() {
			val alcohol = persistGlenAllachie()
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)
			val id = analysisId(analyze())

			val list = json(mockMvcTester.get().uri("/v1/vision/analyses").header("Authorization", "Bearer $accessToken").exchange()).path("data").path(0)
			val detail = json(mockMvcTester.get().uri("/v1/vision/analyses/$id").header("Authorization", "Bearer $accessToken").exchange()).path("data")

			listOf(list, detail).forEach { read ->
				assertThat(read.path("outcome").asText()).isEqualTo("MATCHED")
				assertThat(read.path("alcohol").path("alcoholId").asLong()).isEqualTo(alcohol.id)
				assertThat(read.path("candidates").size()).isZero()
			}
		}

		@Test
		@DisplayName("점수가 다른 두 후보는 점수 순서로 응답하고 POST와 목록, 상세의 후보 순서가 같다")
		fun candidatesAreRankedAndConsistentAcrossReads() {
			// id가 작은 주류의 점수가 더 낮다. 순서가 id 순이 아니라 점수 순임을 확인한다
			val lowerScore = alcoholTestFactory.persistAlcohol(Alcohol.builder().korName("글렌알라키 셰리").engName("GlenAllachie Sherry"))
			val higherScore = alcoholTestFactory.persistAlcohol(Alcohol.builder().korName("글렌알라키 8년 셰리").engName("GlenAllachie 8yo Sherry").age("8"))
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)

			val posted = analyze()

			assertThat(posted).hasStatusOk()
			val data = json(posted).path("data")
			assertThat(data.path("outcome").asText()).isEqualTo("CANDIDATES")
			val expected = listOf(higherScore.id, lowerScore.id)
			assertThat(ids(data.path("candidates"))).isEqualTo(expected)
			val id = data.path("analysisId").asLong()
			val list = json(mockMvcTester.get().uri("/v1/vision/analyses").header("Authorization", "Bearer $accessToken").exchange()).path("data").path(0)
			val detail = json(mockMvcTester.get().uri("/v1/vision/analyses/$id").header("Authorization", "Bearer $accessToken").exchange()).path("data")
			assertThat(ids(list.path("candidates"))).isEqualTo(expected)
			assertThat(ids(detail.path("candidates"))).isEqualTo(expected)
			assertThat(list.path("alcohol").isNull).isTrue()
			assertThat(detail.path("alcohol").isNull).isTrue()
		}

		@Test
		@DisplayName("관리자 한도를 센 ID와 기록의 create_principal_id는 인증 주체의 관리자 ID와 같다")
		fun adminIdComesFromAuthenticationPrincipal() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			val result = analyze()

			assertThat(result).hasStatusOk()
			val analysisId = json(result).path("data").path("analysisId").asLong()
			val auditedAdminId = jdbcTemplate.queryForObject(
				"SELECT create_principal_id FROM vision_analyses WHERE id = ?",
				Long::class.java,
				analysisId
			)
			assertThat(auditedAdminId).isEqualTo(admin.id)
			assertThat(redisTemplate.opsForValue().get("bn:vision:{admission}:admin:${admin.id}")).isEqualTo("1")
			assertThat(redisTemplate.keys("bn:vision:{admission}:admin:*")).containsExactly("bn:vision:{admission}:admin:${admin.id}")
		}

		@Test
		@DisplayName("요청이 관리자 ID를 보내도 인증 주체의 관리자 ID로만 센다")
		fun requestParameterCannotChangeAdminId() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			val result = mockMvcTester.perform(
				multipart("/v1/vision/analyses")
					.file(MockMultipartFile("photo", "label.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(300, 200)))
					.param("adminId", "99999")
					.header("Authorization", "Bearer $accessToken")
			)

			assertThat(result).hasStatusOk()
			assertThat(redisTemplate.keys("bn:vision:{admission}:admin:*")).containsExactly("bn:vision:{admission}:admin:${admin.id}")
		}

		@Test
		@DisplayName("맞는 주류가 없으면 NO_MATCH를 200으로 응답한다")
		fun noMatch() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			val result = analyze()

			assertThat(result).hasStatusOk()
			assertThat(json(result).path("data").path("outcome").asText()).isEqualTo("NO_MATCH")
		}

		@Test
		@DisplayName("글자를 읽지 못하면 UNREADABLE을 200으로 응답한다")
		fun unreadable() {
			imageReadingClient.willSucceed(
				"""{"bottle":true,"labelLegible":false,"englishName":"","koreanName":"","visibleText":"","caskText":"","editionText":"","vintageText":""}"""
			)

			val result = analyze()

			assertThat(result).hasStatusOk()
			assertThat(json(result).path("data").path("outcome").asText()).isEqualTo("UNREADABLE")
		}

		@Test
		@DisplayName("병이 없으면 NOT_BOTTLE을 200으로 응답한다")
		fun notBottle() {
			imageReadingClient.willSucceed(
				"""{"bottle":false,"labelLegible":false,"englishName":"","koreanName":"","visibleText":"","caskText":"","editionText":"","vintageText":""}"""
			)

			val result = analyze()

			assertThat(result).hasStatusOk()
			assertThat(json(result).path("data").path("outcome").asText()).isEqualTo("NOT_BOTTLE")
		}

		@Test
		@DisplayName("같은 이름의 주류가 둘이면 확정하지 않고 순위대로 후보를 응답한다")
		fun candidates() {
			val first = persistGlenAllachie()
			val second = persistGlenAllachie()
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)

			val result = analyze()

			assertThat(result).hasStatusOk()
			val data = json(result).path("data")
			assertThat(data.path("outcome").asText()).isEqualTo("CANDIDATES")
			assertThat(data.path("alcohol").isNull).isTrue()
			assertThat(data.path("candidates").map { it.path("alcoholId").asLong() }).containsExactlyInAnyOrder(first.id, second.id)
		}

		@Test
		@DisplayName("지원하지 않는 형식이면 415 PHOTO_UNSUPPORTED_FORMAT으로 거절하고 모델을 호출하지 않는다")
		fun unsupportedFormat() {
			val result = analyze("not an image".toByteArray())

			assertError(result, 415, "PHOTO_UNSUPPORTED_FORMAT")
			assertThat(imageReadingClient.callCount()).isZero()
		}

		@Test
		@DisplayName("4MB를 넘는 사진이면 413 PHOTO_TOO_LARGE로 거절한다")
		fun fileTooLarge() {
			val result = analyze(VisionTestPhotos.paddedTo(VisionTestPhotos.jpeg(300, 200), 4 * 1024 * 1024 + 1))

			assertError(result, 413, "PHOTO_TOO_LARGE")
			assertThat(imageReadingClient.callCount()).isZero()
		}

		@Test
		@DisplayName("해상도가 한도를 넘으면 413 PHOTO_RESOLUTION_EXCEEDED로 거절한다")
		fun resolutionExceeded() {
			val oversized = VisionTestPhotos.withDeclaredSize(VisionTestPhotos.jpeg(300, 200), 10_001, 10)

			val result = analyze(oversized)

			assertError(result, 413, "PHOTO_RESOLUTION_EXCEEDED")
		}

		@Test
		@DisplayName("디코딩할 수 없는 JPEG이면 422 PHOTO_DECODE_FAILED로 거절한다")
		fun decodeFailed() {
			val broken = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()).copyOf(64)

			val result = analyze(broken)

			assertError(result, 422, "PHOTO_DECODE_FAILED")
		}

		@Test
		@DisplayName("관리자별 호출 한도를 넘으면 429 ANALYSIS_CALL_LIMIT_EXCEEDED로 거절하고 모델을 호출하지 않는다")
		fun callLimitExceeded() {
			redisTemplate.opsForValue().set("bn:vision:{admission}:admin:${admin.id}", "1000000", Duration.ofMinutes(5))

			val result = analyze()

			assertError(result, 429, "ANALYSIS_CALL_LIMIT_EXCEEDED")
			assertThat(imageReadingClient.callCount()).isZero()
		}

		@Test
		@DisplayName("동시 실행 한도를 넘으면 429 ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED로 거절한다")
		fun concurrencyLimitExceeded() {
			val expiresAt = (System.currentTimeMillis() + 300_000).toDouble()
			(1..1000).forEach { redisTemplate.opsForZSet().add("bn:vision:{admission}:slots", "occupied-$it", expiresAt) }

			val result = analyze()

			assertError(result, 429, "ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED")
			assertThat(imageReadingClient.callCount()).isZero()
		}

		@Test
		@DisplayName("모델을 일시적으로 호출할 수 없으면 503 LABEL_READER_UNAVAILABLE로 응답한다")
		fun readerUnavailable() {
			imageReadingClient.willFail(ImageReadingFailureType.TIMEOUT)

			assertError(analyze(), 503, "LABEL_READER_UNAVAILABLE")
		}

		@Test
		@DisplayName("모델 설정이 없으면 503 LABEL_READER_NOT_CONFIGURED로 응답한다")
		fun readerNotConfigured() {
			imageReadingClient.willFail(ImageReadingFailureType.NOT_CONFIGURED)

			assertError(analyze(), 503, "LABEL_READER_NOT_CONFIGURED")
		}

		@Test
		@DisplayName("모델이 요청을 거절하면 502 LABEL_READER_REJECTED로 응답한다")
		fun readerRejected() {
			imageReadingClient.willFail(ImageReadingFailureType.REFUSED)

			assertError(analyze(), 502, "LABEL_READER_REJECTED")
		}

		@Test
		@DisplayName("모델 출력이 라벨 형식이 아니면 502 LABEL_OUTPUT_INVALID로 응답한다")
		fun invalidLabelOutput() {
			imageReadingClient.willSucceed("[1, 2]")

			assertError(analyze(), 502, "LABEL_OUTPUT_INVALID")
		}

		@Test
		@DisplayName("사진을 저장하지 못하면 503 PHOTO_STORAGE_FAILED로 응답하고 분석 기록을 남기지 않는다")
		fun photoStorageFailed() {
			photoStorage.storing = false
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			assertError(analyze(), 503, "PHOTO_STORAGE_FAILED")
			assertThat(count("vision_analyses")).isZero()
		}

		@Test
		@DisplayName("같은 photo 이름으로 두 장을 보내면 400 PHOTO_SINGLE_REQUIRED로 거절하고 모델 호출과 기록이 없다")
		fun duplicatePhotoName() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val request = multipart("/v1/vision/analyses")
				.file(MockMultipartFile("photo", "a.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(300, 200)))
				.file(MockMultipartFile("photo", "b.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(310, 200)))
				.header("Authorization", "Bearer $accessToken")

			assertError(mockMvcTester.perform(request), 400, "PHOTO_SINGLE_REQUIRED")
			assertNothingHappened()
		}

		@Test
		@DisplayName("photo 말고 다른 이름의 파일을 더 보내면 400 PHOTO_SINGLE_REQUIRED로 거절하고 모델 호출과 기록이 없다")
		fun extraFileWithOtherName() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val request = multipart("/v1/vision/analyses")
				.file(MockMultipartFile("photo", "a.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(300, 200)))
				.file(MockMultipartFile("other", "b.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(310, 200)))
				.header("Authorization", "Bearer $accessToken")

			assertError(mockMvcTester.perform(request), 400, "PHOTO_SINGLE_REQUIRED")
			assertNothingHappened()
		}

		@Test
		@DisplayName("photo 파일이 비어 있으면 400 PHOTO_REQUIRED로 거절하고 모델 호출과 기록이 없다")
		fun emptyPhoto() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			assertError(analyze(ByteArray(0)), 400, "PHOTO_REQUIRED")
			assertNothingHappened()
		}

		@Test
		@DisplayName("분석 기록을 저장하지 못하면 500 ANALYSIS_RECORD_FAILED로 응답하고 사진 객체를 남기지 않는다")
		fun recordFailed() {
			analysisRepository.failOnSave = true
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val storedBefore = photoStorage.count()

			assertError(analyze(), 500, "ANALYSIS_RECORD_FAILED")
			assertThat(count("vision_analyses")).isZero()
			assertThat(photoStorage.count()).isEqualTo(storedBefore)
		}

		@Test
		@DisplayName("모델 호출이 실패해도 기록은 남고 목록과 상세가 같은 실패 단계와 사유를 보여 준다")
		fun failedAnalysisIsReadableWithSameReason() {
			imageReadingClient.willFail(ImageReadingFailureType.TIMEOUT)

			assertError(analyze(), 503, "LABEL_READER_UNAVAILABLE")

			val list = json(mockMvcTester.get().uri("/v1/vision/analyses").header("Authorization", "Bearer $accessToken").exchange()).path("data").path(0)
			val id = list.path("id").asLong()
			val detail = json(mockMvcTester.get().uri("/v1/vision/analyses/$id").header("Authorization", "Bearer $accessToken").exchange()).path("data")
			listOf(list, detail).forEach { read ->
				assertThat(read.path("outcome").asText()).isEqualTo("FAILED")
				assertThat(read.path("failureStage").asText()).isEqualTo("LABEL_READING")
				assertThat(read.path("failureReason").asText()).isEqualTo("READER_UNAVAILABLE")
			}
		}

		@Test
		@DisplayName("photo part가 없으면 400 PHOTO_REQUIRED로 거절한다")
		fun missingPhotoPart() {
			val result = mockMvcTester.perform(
				multipart("/v1/vision/analyses")
					.file(MockMultipartFile("other", "other.jpg", MediaType.IMAGE_JPEG_VALUE, VisionTestPhotos.jpeg(30, 20)))
					.header("Authorization", "Bearer $accessToken")
			)

			assertError(result, 400, "PHOTO_REQUIRED")
		}

		@Test
		@DisplayName("multipart가 아닌 요청이면 400 PHOTO_REQUIRED로 거절한다")
		fun notMultipart() {
			val result = mockMvcTester.post().uri("/v1/vision/analyses")
				.header("Authorization", "Bearer $accessToken")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{}")
				.exchange()

			assertError(result, 400, "PHOTO_REQUIRED")
		}
	}

	@Nested
	@DisplayName("분석 기록 목록·상세·삭제 API")
	inner class Records {

		@Test
		@DisplayName("목록은 최근 기록부터 page와 size로 나누고 전체 건수와 주류 이름을 담는다")
		fun list() {
			val alcohol = persistGlenAllachie()
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val older = analysisId(analyze(VisionTestPhotos.jpeg(300, 200)))
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)
			// 같은 사진이면 판독 캐시를 재사용하므로 다른 사진을 올린다
			val newer = analysisId(analyze(VisionTestPhotos.jpeg(310, 200)))

			val first = mockMvcTester.get().uri("/v1/vision/analyses").param("page", "0").param("size", "1")
				.header("Authorization", "Bearer $accessToken").exchange()
			val second = mockMvcTester.get().uri("/v1/vision/analyses").param("page", "1").param("size", "1")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(first).hasStatusOk()
			val firstJson = json(first)
			assertThat(firstJson.path("data").map { it.path("id").asLong() }).containsExactly(newer)
			assertThat(firstJson.path("data").path(0).path("alcohol").path("alcoholId").asLong()).isEqualTo(alcohol.id)
			assertThat(firstJson.path("data").path(0).path("alcohol").path("korName").asText()).isEqualTo("글렌알라키 8년")
			assertThat(firstJson.path("meta").path("totalElements").asLong()).isEqualTo(2)
			assertThat(firstJson.path("meta").path("totalPages").asInt()).isEqualTo(2)
			assertThat(json(second).path("data").map { it.path("id").asLong() }).containsExactly(older)
		}

		@Test
		@DisplayName("목록에 keyword와 outcome을 주면 라벨 이름과 결과가 맞는 기록만 돌려준다")
		fun listFiltersByKeywordAndOutcome() {
			persistGlenAllachie()
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val unknown = analysisId(analyze(VisionTestPhotos.jpeg(300, 200)))
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)
			val glenAllachie = analysisId(analyze(VisionTestPhotos.jpeg(310, 200)))

			val byKeyword = mockMvcTester.get().uri("/v1/vision/analyses").param("keyword", "GLENALLACHIE")
				.header("Authorization", "Bearer $accessToken").exchange()
			val byOutcome = mockMvcTester.get().uri("/v1/vision/analyses").param("outcome", "NO_MATCH")
				.header("Authorization", "Bearer $accessToken").exchange()
			val none = mockMvcTester.get().uri("/v1/vision/analyses").param("keyword", "GLENALLACHIE").param("outcome", "NO_MATCH")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(byKeyword).hasStatusOk()
			assertThat(json(byKeyword).path("data").map { it.path("id").asLong() }).containsExactly(glenAllachie)
			assertThat(json(byKeyword).path("meta").path("totalElements").asLong()).isEqualTo(1)
			assertThat(json(byOutcome).path("data").map { it.path("id").asLong() }).containsExactly(unknown)
			assertThat(json(none).path("data")).isEmpty()
		}

		@Test
		@DisplayName("outcome이 없는 값이거나 keyword가 100자를 넘으면 400으로 거절한다")
		fun listRejectsInvalidSearchCondition() {
			val badOutcome = mockMvcTester.get().uri("/v1/vision/analyses").param("outcome", "WRONG")
				.header("Authorization", "Bearer $accessToken").exchange()
			val longKeyword = mockMvcTester.get().uri("/v1/vision/registration-requests").param("keyword", "a".repeat(101))
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(badOutcome).hasStatus(400)
			assertError(longKeyword, 400, INVALID_REQUEST)
		}

		@Test
		@DisplayName("페이지 크기가 범위를 벗어나면 400으로 거절한다")
		fun listRejectsInvalidSize() {
			val result = mockMvcTester.get().uri("/v1/vision/analyses").param("size", "101")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertError(result, 400, INVALID_REQUEST)
		}

		@Test
		@DisplayName("page * size가 Int 범위를 넘으면 두 목록 모두 400으로 거절하고 바로 앞 경계는 빈 페이지를 200으로 응답한다")
		fun listPageOffsetBoundary() {
			listOf("/v1/vision/analyses", "/v1/vision/registration-requests").forEach { uri ->
				val within = mockMvcTester.get().uri(uri).param("page", "21474836").param("size", "100")
					.header("Authorization", "Bearer $accessToken").exchange()
				val over = mockMvcTester.get().uri(uri).param("page", "21474837").param("size", "100")
					.header("Authorization", "Bearer $accessToken").exchange()

				assertThat(within).describedAs(uri).hasStatusOk()
				assertThat(json(within).path("data").size()).describedAs(uri).isZero()
				assertError(over, 400, INVALID_REQUEST)
			}
		}

		@Test
		@DisplayName("상세는 라벨 값과 단계 기록, 사진을 볼 수 있는 URL을 담는다")
		fun detail() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())

			val result = mockMvcTester.get().uri("/v1/vision/analyses/$id")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(result).hasStatusOk()
			val data = json(result).path("data")
			assertThat(data.path("id").asLong()).isEqualTo(id)
			assertThat(data.path("outcome").asText()).isEqualTo("NO_MATCH")
			assertThat(data.path("photoUrl").asText()).startsWith("https://fake-cloudfront.net/server/vision/analyses/")
			assertThat(data.path("label").path("englishName").asText()).isEqualTo("Unknown Malt")
			assertThat(data.path("stages").size()).isPositive()
			assertThat(data.path("model").asText()).isEqualTo(FakeImageReadingClient.DEFAULT_MODEL)
		}

		@Test
		@DisplayName("이후 버전이 남긴 모르는 단계가 있어도 목록과 상세는 200으로 응답하고 그 단계 값은 null이다")
		fun unknownStageIsReadable() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())
			jdbcTemplate.update(
				"UPDATE vision_analyses SET stages = JSON_ARRAY_APPEND(stages, '$', CAST('{\"stage\":\"FUTURE_STAGE\",\"outcome\":\"FUTURE_OUTCOME\",\"elapsedMs\":5}' AS JSON)) WHERE id = ?",
				id
			)

			val detail = mockMvcTester.get().uri("/v1/vision/analyses/$id")
				.header("Authorization", "Bearer $accessToken").exchange()
			val list = mockMvcTester.get().uri("/v1/vision/analyses")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(detail).hasStatusOk()
			assertThat(list).hasStatusOk()
			val last = json(detail).path("data").path("stages").last()
			assertThat(last.path("stage").isNull).isTrue()
			assertThat(last.path("outcome").isNull).isTrue()
			assertThat(last.path("elapsedMs").asLong()).isEqualTo(5)
		}

		@Test
		@DisplayName("LLM 호출 기록은 판정과 판독의 지시문·응답을 순서대로 담고 판독 캐시를 쓴 분석에는 판독 호출이 없다")
		fun llmCalls() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val first = analysisId(analyze())
			val cached = analysisId(analyze())

			val result = mockMvcTester.get().uri("/v1/vision/analyses/$first/llm-calls")
				.header("Authorization", "Bearer $accessToken").exchange()
			val cachedResult = mockMvcTester.get().uri("/v1/vision/analyses/$cached/llm-calls")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(result).hasStatusOk()
			val calls = json(result).path("data")
			assertThat(calls.map { it.path("stage").asText() }).containsExactly("PHOTO_GATE", "LABEL_READING")
			val gate = calls.path(0)
			assertThat(gate.path("instructions").asText()).startsWith("사진 속 주류 병에서 제품 검색에 사용할 라벨 단서를")
			assertThat(gate.path("options").has("NO_BOTTLE")).isTrue()
			// 테스트의 결정 모델은 결과를 정하지 않아 미설정 실패를 돌려준다
			assertThat(gate.path("failure").asText()).startsWith("NOT_CONFIGURED")
			val reading = calls.path(1)
			assertThat(reading.path("model").asText()).isEqualTo(FakeImageReadingClient.DEFAULT_MODEL)
			assertThat(reading.path("instructions").asText()).startsWith("사진 속 주류 병의 라벨을 판독합니다.")
			assertThat(reading.path("output").asText()).contains("Unknown Malt")
			assertThat(reading.path("promptVersion").asText()).hasSize(16)
			assertThat(reading.path("elapsedMs").isNumber).isTrue()
			assertThat(json(cachedResult).path("data").map { it.path("stage").asText() }).doesNotContain("LABEL_READING")

			val missing = mockMvcTester.get().uri("/v1/vision/analyses/999999/llm-calls")
				.header("Authorization", "Bearer $accessToken").exchange()
			assertError(missing, 404, "ANALYSIS_NOT_FOUND")
		}

		@Test
		@DisplayName("정답 주류를 기록하면 상세와 목록에 정답과 주류 이름이 나오고 지우면 사라진다")
		fun verification() {
			val alcohol = persistGlenAllachie()
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())

			val put = mockMvcTester.put().uri("/v1/vision/analyses/$id/verification")
				.header("Authorization", "Bearer $accessToken").contentType(MediaType.APPLICATION_JSON)
				.content("""{"status":"ALCOHOL","alcoholId":${alcohol.id}}""").exchange()
			val detail = mockMvcTester.get().uri("/v1/vision/analyses/$id")
				.header("Authorization", "Bearer $accessToken").exchange()
			val list = mockMvcTester.get().uri("/v1/vision/analyses")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(put).hasStatusOk()
			assertThat(json(put).path("data").path("status").asText()).isEqualTo("ALCOHOL")
			assertThat(json(put).path("data").path("alcohol").path("korName").asText()).isEqualTo("글렌알라키 8년")
			val verification = json(detail).path("data").path("verification")
			assertThat(verification.path("alcohol").path("alcoholId").asLong()).isEqualTo(alcohol.id)
			assertThat(verification.path("verifiedBy").asLong()).isEqualTo(admin.id)
			assertThat(json(list).path("data").path(0).path("verification").path("status").asText()).isEqualTo("ALCOHOL")

			val cleared = mockMvcTester.delete().uri("/v1/vision/analyses/$id/verification")
				.header("Authorization", "Bearer $accessToken").exchange()
			val after = mockMvcTester.get().uri("/v1/vision/analyses/$id")
				.header("Authorization", "Bearer $accessToken").exchange()
			assertThat(cleared).hasStatusOk()
			assertThat(json(after).path("data").path("verification").isNull).isTrue()
		}

		@Test
		@DisplayName("정답 상태와 주류가 맞지 않거나 주류·분석 기록이 없으면 정답 기록을 거절한다")
		fun verificationRejectsInvalidInput() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())
			fun put(analysis: Long, body: String) = mockMvcTester.put().uri("/v1/vision/analyses/$analysis/verification")
				.header("Authorization", "Bearer $accessToken").contentType(MediaType.APPLICATION_JSON).content(body).exchange()

			assertError(put(id, """{"status":"ALCOHOL"}"""), 400, "VERIFICATION_ALCOHOL_REQUIRED")
			assertError(put(id, """{"status":"NOT_LISTED","alcoholId":1}"""), 400, "VERIFICATION_ALCOHOL_NOT_ALLOWED")
			assertError(put(id, """{"status":"ALCOHOL","alcoholId":999999}"""), 404, "VERIFICATION_ALCOHOL_NOT_FOUND")
			assertError(put(999999, """{"status":"UNUSABLE"}"""), 404, "ANALYSIS_NOT_FOUND")
			assertError(put(id, """{}"""), 400, INVALID_REQUEST)
		}

		@Test
		@DisplayName("없는 분석 기록의 상세를 조회하면 404 ANALYSIS_NOT_FOUND로 응답한다")
		fun detailNotFound() {
			val result = mockMvcTester.get().uri("/v1/vision/analyses/404404")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertError(result, 404, "ANALYSIS_NOT_FOUND")
		}

		@Test
		@DisplayName("분석 기록을 삭제하면 기록과 사진 객체가 사라진다")
		fun delete() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())
			val photoKey = jdbcTemplate.queryForObject("SELECT photo_object_key FROM vision_analyses WHERE id = ?", String::class.java, id)!!
			assertThat(photoStorage.find(photoKey)).isPresent

			val result = deleteAs(accessToken, "/v1/vision/analyses/$id")

			assertThat(result).hasStatusOk()
			assertThat(count("vision_analyses")).isZero()
			assertThat(photoStorage.find(photoKey)).isEmpty
		}

		@Test
		@DisplayName("등록 요청이 있는 분석 기록을 삭제하면 기록만 지우고 사진 객체는 남긴다")
		fun deleteKeepsPhotoUsedByRegistration() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())
			val photoKey = jdbcTemplate.queryForObject("SELECT photo_object_key FROM vision_analyses WHERE id = ?", String::class.java, id)!!
			assertThat(postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to id))).hasStatusOk()

			val result = deleteAs(accessToken, "/v1/vision/analyses/$id")

			assertThat(result).hasStatusOk()
			assertThat(count("vision_analyses")).isZero()
			assertThat(count("vision_registration_requests")).isEqualTo(1)
			assertThat(photoStorage.find(photoKey)).isPresent
		}

		@Test
		@DisplayName("없는 분석 기록을 삭제하면 404 ANALYSIS_NOT_FOUND로 응답한다")
		fun deleteNotFound() {
			assertError(deleteAs(accessToken, "/v1/vision/analyses/404404"), 404, "ANALYSIS_NOT_FOUND")
		}
	}

	@Nested
	@DisplayName("등록 요청 API")
	inner class Registrations {

		@Test
		@DisplayName("주류를 찾지 못한 분석에 요청하면 라벨 값과 사진 URL을 담은 요청을 만든다")
		fun create() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())

			val result = postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to id))

			assertThat(result).hasStatusOk()
			val data = json(result).path("data")
			assertThat(data.path("id").asLong()).isPositive()
			assertThat(data.path("analysisId").asLong()).isEqualTo(id)
			assertThat(data.path("label").path("englishName").asText()).isEqualTo("Unknown Malt")
			assertThat(data.path("photoUrl").asText()).startsWith("https://fake-cloudfront.net/server/vision/analyses/")
			assertThat(count("vision_registration_requests")).isEqualTo(1)
		}

		@Test
		@DisplayName("같은 분석에 다시 요청하면 새로 만들지 않고 기존 요청을 돌려준다")
		fun createTwice() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())

			val first = json(postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to id)))
			val second = json(postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to id)))

			assertThat(second.path("data").path("id").asLong()).isEqualTo(first.path("data").path("id").asLong())
			assertThat(count("vision_registration_requests")).isEqualTo(1)
		}

		@Test
		@DisplayName("주류를 확정한 분석에 요청하면 400 REGISTRATION_NOT_ALLOWED로 거절한다")
		fun createForMatchedAnalysis() {
			persistGlenAllachie()
			imageReadingClient.willSucceed(GLENALLACHIE_LABEL)
			val id = analysisId(analyze())

			val result = postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to id))

			assertError(result, 400, "REGISTRATION_NOT_ALLOWED")
			assertThat(count("vision_registration_requests")).isZero()
		}

		@Test
		@DisplayName("없는 분석에 요청하면 404 ANALYSIS_NOT_FOUND로 응답한다")
		fun createForMissingAnalysis() {
			assertError(postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to 404404)), 404, "ANALYSIS_NOT_FOUND")
		}

		@Test
		@DisplayName("JSON이 아닌 본문으로 요청하면 415 UNSUPPORTED_CONTENT_TYPE으로 거절하고 요청을 만들지 않는다")
		fun createWithUnsupportedContentType() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)
			val id = analysisId(analyze())

			val result = mockMvcTester.post().uri("/v1/vision/registration-requests")
				.contentType(MediaType.TEXT_PLAIN)
				.content("""{"analysisId":$id}""")
				.withToken(accessToken)

			assertError(result, 415, "UNSUPPORTED_CONTENT_TYPE")
			assertThat(count("vision_registration_requests")).isZero()
		}

		@Test
		@DisplayName("analysisId가 없으면 400으로 거절한다")
		fun createWithoutAnalysisId() {
			val result = postAs(accessToken, "/v1/vision/registration-requests", emptyMap<String, Any>())

			assertError(result, 400, INVALID_REQUEST)
		}

		@Test
		@DisplayName("목록은 최근 요청부터 page와 size로 나누고 상세는 같은 요청을 돌려준다")
		fun listAndDetail() {
			val ids = (1..2).map { index ->
				imageReadingClient.willSucceed(UNKNOWN_LABEL)
				val analysisId = analysisId(analyze(VisionTestPhotos.jpeg(300 + index, 200)))
				json(postAs(accessToken, "/v1/vision/registration-requests", mapOf("analysisId" to analysisId))).path("data").path("id").asLong()
			}

			val list = mockMvcTester.get().uri("/v1/vision/registration-requests").param("page", "0").param("size", "1")
				.header("Authorization", "Bearer $accessToken").exchange()
			val detail = mockMvcTester.get().uri("/v1/vision/registration-requests/${ids[0]}")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertThat(list).hasStatusOk()
			assertThat(json(list).path("data").map { it.path("id").asLong() }).containsExactly(ids[1])
			assertThat(json(list).path("meta").path("totalElements").asLong()).isEqualTo(2)
			assertThat(detail).hasStatusOk()
			assertThat(json(detail).path("data").path("id").asLong()).isEqualTo(ids[0])
		}

		@Test
		@DisplayName("등록 요청 목록의 페이지 크기가 범위를 벗어나면 400으로 거절한다")
		fun listRejectsInvalidSize() {
			val result = mockMvcTester.get().uri("/v1/vision/registration-requests").param("size", "0")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertError(result, 400, INVALID_REQUEST)
		}

		@Test
		@DisplayName("없는 등록 요청의 상세를 조회하면 404 REGISTRATION_NOT_FOUND로 응답한다")
		fun detailNotFound() {
			val result = mockMvcTester.get().uri("/v1/vision/registration-requests/404404")
				.header("Authorization", "Bearer $accessToken").exchange()

			assertError(result, 404, "REGISTRATION_NOT_FOUND")
		}
	}

	@Nested
	@DisplayName("인증과 권한")
	inner class Authorization {

		@Test
		@DisplayName("토큰이 없으면 모든 엔드포인트가 403으로 거절하고 모델을 호출하지 않는다")
		fun withoutToken() {
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			endpoints().forEach { (name, request) ->
				assertThat(request(null)).describedAs(name).hasStatus(403)
			}
			assertThat(imageReadingClient.callCount()).isZero()
			assertThat(count("vision_analyses")).isZero()
		}

		@Test
		@DisplayName("일반 사용자 토큰이면 모든 엔드포인트가 403으로 거절하고 모델을 호출하지 않는다")
		fun withUserToken() {
			val user = userTestFactory.persistUser()
			val userToken = jwtTokenProvider.generateToken(user.email, user.role, user.id).accessToken()
			imageReadingClient.willSucceed(UNKNOWN_LABEL)

			endpoints().forEach { (name, request) ->
				assertThat(request(userToken)).describedAs(name).hasStatus(403)
			}
			assertThat(imageReadingClient.callCount()).isZero()
			assertThat(count("vision_analyses")).isZero()
		}

		private fun endpoints(): Map<String, (String?) -> MvcTestResult> = mapOf(
			"POST analyses" to { token -> analyzeAs(token, VisionTestPhotos.jpeg(300, 200)) },
			"GET analyses" to { token -> mockMvcTester.get().uri("/v1/vision/analyses").withToken(token) },
			"GET analyses/{id}" to { token -> mockMvcTester.get().uri("/v1/vision/analyses/1").withToken(token) },
			"DELETE analyses/{id}" to { token -> mockMvcTester.delete().uri("/v1/vision/analyses/1").withToken(token) },
			"POST registration-requests" to { token ->
				mockMvcTester.post().uri("/v1/vision/registration-requests")
					.contentType(MediaType.APPLICATION_JSON).content("""{"analysisId":1}""").withToken(token)
			},
			"GET registration-requests" to { token -> mockMvcTester.get().uri("/v1/vision/registration-requests").withToken(token) },
			"GET registration-requests/{id}" to { token -> mockMvcTester.get().uri("/v1/vision/registration-requests/1").withToken(token) }
		)
	}

	private fun org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder.withToken(token: String?): MvcTestResult = (if (token == null) this else header("Authorization", "Bearer $token")).exchange()

	private fun analyze(photo: ByteArray = VisionTestPhotos.jpeg(300, 200)): MvcTestResult = analyzeAs(accessToken, photo)

	private fun analyzeAs(token: String?, photo: ByteArray): MvcTestResult {
		val request = multipart("/v1/vision/analyses")
			.file(MockMultipartFile("photo", "label.jpg", MediaType.IMAGE_JPEG_VALUE, photo))
		if (token != null) {
			request.header("Authorization", "Bearer $token")
		}
		return mockMvcTester.perform(request)
	}

	private fun persistGlenAllachie(): Alcohol = alcoholTestFactory.persistAlcohol(
		Alcohol.builder().korName("글렌알라키 8년").engName("GlenAllachie 8yo").age("8")
	)

	private fun ids(candidates: JsonNode): List<Long> = candidates.map { it.path("alcoholId").asLong() }

	// 거절한 요청은 모델을 부르지 않고 기록, 사진 객체, 관리자 호출 건수를 남기지 않는다
	private fun assertNothingHappened() {
		assertThat(imageReadingClient.callCount()).isZero()
		assertThat(count("vision_analyses")).isZero()
		assertThat(photoStorage.count()).isEqualTo(storedAtStart)
		assertThat(redisTemplate.keys("bn:vision:{admission}:admin:*")).isEmpty()
	}

	private fun json(result: MvcTestResult): JsonNode = mapper.readTree(result.response.contentAsString)

	private fun analysisId(result: MvcTestResult): Long {
		assertThat(result).hasStatusOk()
		return json(result).path("data").path("analysisId").asLong()
	}

	// 상태와 오류 코드를 함께 확인해 의도한 실패 경로를 탔는지 검증한다
	private fun assertError(result: MvcTestResult, status: Int, code: String) {
		assertThat(result).hasStatus(status)
		val body = json(result)
		assertThat(body.path("success").asBoolean()).isFalse()
		assertThat(body.path("errors").path(0).path("code").asText()).isEqualTo(code)
	}

	private fun count(table: String): Long = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Long::class.java)!!

	companion object {
		private const val GLENALLACHIE_LABEL = """{"bottle":true,"labelLegible":true,"englishName":"GlenAllachie 8yo","koreanName":"글렌알라키 8년","visibleText":"AGED 8 YEARS","caskText":"","editionText":"","vintageText":""}"""
		private const val INVALID_REQUEST = "INVALID_REQUEST_VALUE"
		private const val UNKNOWN_LABEL = """{"bottle":true,"labelLegible":true,"englishName":"Unknown Malt","koreanName":"","visibleText":"","caskText":"","editionText":"","vintageText":""}"""
	}
}
