package app.bottlenote.vision.controller

import app.bottlenote.global.data.response.GlobalResponse
import app.bottlenote.global.dto.response.AdminResultResponse
import app.bottlenote.global.security.SecurityContextUtil
import app.bottlenote.user.exception.UserException
import app.bottlenote.user.exception.UserExceptionCode
import app.bottlenote.vision.controller.docs.AdminVisionApiDocs
import app.bottlenote.vision.dto.request.AdminVisionAnalysisSearchRequest
import app.bottlenote.vision.dto.request.AdminVisionRegistrationCreateRequest
import app.bottlenote.vision.dto.request.AdminVisionRegistrationSearchRequest
import app.bottlenote.vision.dto.request.AdminVisionVerificationRequest
import app.bottlenote.vision.dto.request.VisionAnalysisRequest
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode
import app.bottlenote.vision.service.AdminVisionQueryService
import app.bottlenote.vision.service.AdminVisionResultConverter
import app.bottlenote.vision.service.VisionAnalysisRecordService
import app.bottlenote.vision.service.VisionAnalysisService
import app.bottlenote.vision.service.VisionRegistrationService
import app.bottlenote.vision.service.VisionVerificationService
import io.swagger.v3.oas.annotations.Parameter
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.multipart.MultipartHttpServletRequest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 명령(분석, 삭제, 등록 요청)은 vision의 공개 서비스를 직접 호출한다. 이 컨트롤러와 변환기에는 @Transactional을 두지 않는다.
// 분석은 모델 응답을 기다리는 동안 DB 연결을 잡지 않아야 하고, 등록 요청은 상위 트랜잭션 없이 READ_COMMITTED로 실행해야
// 교착과 옛 스냅샷 문제가 생기지 않는다. 이 전제는 VisionCommandTransactionRules가 검사한다.
@RestController
@RequestMapping("/vision")
@AdminVisionApiDocs.ApiTag
class AdminVisionController(
	private val visionAnalysisService: VisionAnalysisService,
	private val visionAnalysisRecordService: VisionAnalysisRecordService,
	private val visionRegistrationService: VisionRegistrationService,
	private val resultConverter: AdminVisionResultConverter,
	private val queryService: AdminVisionQueryService,
	private val visionVerificationService: VisionVerificationService
) {
	@AdminVisionApiDocs.CreateAnalysis
	@PostMapping("/analyses", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
	fun createAnalysis(
		@RequestPart("photo") photo: MultipartFile,
		@Parameter(hidden = true) request: MultipartHttpServletRequest
	): ResponseEntity<GlobalResponse> {
		// 바이트를 읽기 전에 파일이 photo 필드의 한 장뿐인지 확인한다. 단일 파라미터는 같은 이름의 첫 파일만 받기 때문이다.
		requireSinglePhoto(request)
		if (photo.isEmpty) {
			throw VisionException(VisionExceptionCode.PHOTO_REQUIRED)
		}
		// 관리자 ID는 인증 주체에서만 꺼낸다. 요청 값으로 받지 않는다.
		val result = visionAnalysisService.analyze(VisionAnalysisRequest(requiredAdminId(), photo.bytes))
		return GlobalResponse.ok(resultConverter.toAnalysisResponse(result))
	}

	@AdminVisionApiDocs.SearchAnalyses
	@GetMapping("/analyses")
	fun searchAnalyses(
		@ParameterObject @ModelAttribute @Valid request: AdminVisionAnalysisSearchRequest
	): ResponseEntity<GlobalResponse> = ResponseEntity.ok(queryService.searchAnalyses(request.keyword, request.outcome, request.page, request.size))

	@AdminVisionApiDocs.GetAnalysis
	@GetMapping("/analyses/{analysisId}")
	fun getAnalysis(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(queryService.getAnalysis(analysisId))

	@AdminVisionApiDocs.GetLlmCalls
	@GetMapping("/analyses/{analysisId}/llm-calls")
	fun getLlmCalls(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(queryService.getLlmCalls(analysisId))

	@AdminVisionApiDocs.Verify
	@PutMapping("/analyses/{analysisId}/verification")
	fun updateVerification(
		@PathVariable analysisId: Long,
		@RequestBody @Valid request: AdminVisionVerificationRequest
	): ResponseEntity<GlobalResponse> {
		val verification = visionVerificationService.verify(analysisId, request.status!!, request.alcoholId, requiredAdminId())
		return GlobalResponse.ok(queryService.verificationItem(verification))
	}

	@AdminVisionApiDocs.ClearVerification
	@DeleteMapping("/analyses/{analysisId}/verification")
	fun deleteVerification(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> {
		visionVerificationService.clear(analysisId)
		return GlobalResponse.ok(
			AdminResultResponse(
				"VERIFICATION_CLEARED",
				"분석 기록의 정답을 지웠습니다.",
				analysisId,
				LocalDateTime.now().format(RESPONSE_AT)
			)
		)
	}

	@AdminVisionApiDocs.DeleteAnalysis
	@DeleteMapping("/analyses/{analysisId}")
	fun deleteAnalysis(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> {
		visionAnalysisRecordService.delete(analysisId)
		return GlobalResponse.ok(
			AdminResultResponse(
				"ANALYSIS_DELETED",
				"분석 기록이 삭제되었습니다.",
				analysisId,
				LocalDateTime.now().format(RESPONSE_AT)
			)
		)
	}

	@AdminVisionApiDocs.CreateRegistration
	@PostMapping("/registration-requests")
	fun createRegistration(
		@RequestBody @Valid request: AdminVisionRegistrationCreateRequest
	): ResponseEntity<GlobalResponse> {
		val item = visionRegistrationService.request(request.analysisId!!)
		return GlobalResponse.ok(resultConverter.toRegistrationResponse(item))
	}

	@AdminVisionApiDocs.SearchRegistrations
	@GetMapping("/registration-requests")
	fun searchRegistrations(
		@ParameterObject @ModelAttribute @Valid request: AdminVisionRegistrationSearchRequest
	): ResponseEntity<GlobalResponse> = ResponseEntity.ok(queryService.searchRegistrations(request.keyword, request.page, request.size))

	@AdminVisionApiDocs.GetRegistration
	@GetMapping("/registration-requests/{registrationId}")
	fun getRegistration(
		@PathVariable registrationId: Long
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(queryService.getRegistration(registrationId))

	private fun requireSinglePhoto(request: MultipartHttpServletRequest) {
		val files = request.multiFileMap
		val photos = files[PHOTO_FIELD]
		if (files.values.sumOf { it.size } != 1 || photos?.size != 1) {
			throw VisionException(VisionExceptionCode.PHOTO_SINGLE_REQUIRED)
		}
	}

	private fun requiredAdminId(): Long = SecurityContextUtil.getAdminUserIdByContext()
		.orElseThrow { UserException(UserExceptionCode.REQUIRED_USER_ID) }

	companion object {
		private const val PHOTO_FIELD = "photo"

		// 다른 admin 삭제 응답(AdminResultResponse.of)과 같은 형식
		private val RESPONSE_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	}
}
