package app.bottlenote.vision.presentation

import app.bottlenote.global.data.response.GlobalResponse
import app.bottlenote.global.dto.response.AdminResultResponse
import app.bottlenote.global.security.SecurityContextUtil
import app.bottlenote.user.exception.UserException
import app.bottlenote.user.exception.UserExceptionCode
import app.bottlenote.vision.dto.request.AdminVisionPageRequest
import app.bottlenote.vision.dto.request.AdminVisionRegistrationCreateRequest
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode
import app.bottlenote.vision.presentation.docs.AdminVisionApiDocs
import app.bottlenote.vision.service.AdminVisionAnalysisService
import app.bottlenote.vision.service.AdminVisionQueryService
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.MultipartFile
import org.springframework.web.multipart.support.MissingServletRequestPartException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// 이 컨트롤러와 호출하는 서비스에는 @Transactional을 두지 않는다. 분석은 모델 응답을 기다리는 동안 DB 연결을 잡지 않아야 하고,
// 등록 요청은 상위 트랜잭션 없이 READ_COMMITTED로 실행해야 교착과 옛 스냅샷 문제가 생기지 않는다.
@RestController
@RequestMapping("/vision")
@AdminVisionApiDocs.ApiTag
class AdminVisionController(
	private val adminVisionAnalysisService: AdminVisionAnalysisService,
	private val adminVisionQueryService: AdminVisionQueryService
) {
	@AdminVisionApiDocs.Analyze
	@PostMapping("/analyses", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
	fun analyze(
		@RequestPart("photo", required = false) photo: MultipartFile?
	): ResponseEntity<GlobalResponse> {
		if (photo == null || photo.isEmpty) {
			throw VisionException(VisionExceptionCode.PHOTO_REQUIRED)
		}
		// 관리자 ID는 인증 주체에서만 꺼낸다. 요청 값으로 받지 않는다.
		return GlobalResponse.ok(adminVisionAnalysisService.analyze(requiredAdminId(), photo.bytes))
	}

	@AdminVisionApiDocs.ListAnalyses
	@GetMapping("/analyses")
	fun listAnalyses(
		@ParameterObject @ModelAttribute @Valid request: AdminVisionPageRequest
	): ResponseEntity<GlobalResponse> = ResponseEntity.ok(adminVisionQueryService.searchAnalyses(request.page, request.size))

	@AdminVisionApiDocs.GetAnalysis
	@GetMapping("/analyses/{analysisId}")
	fun getAnalysis(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(adminVisionQueryService.getAnalysis(analysisId))

	@AdminVisionApiDocs.DeleteAnalysis
	@DeleteMapping("/analyses/{analysisId}")
	fun deleteAnalysis(
		@PathVariable analysisId: Long
	): ResponseEntity<GlobalResponse> {
		adminVisionAnalysisService.delete(analysisId)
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
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(adminVisionAnalysisService.requestRegistration(request.analysisId!!))

	@AdminVisionApiDocs.ListRegistrations
	@GetMapping("/registration-requests")
	fun listRegistrations(
		@ParameterObject @ModelAttribute @Valid request: AdminVisionPageRequest
	): ResponseEntity<GlobalResponse> = ResponseEntity.ok(adminVisionQueryService.searchRegistrations(request.page, request.size))

	@AdminVisionApiDocs.GetRegistration
	@GetMapping("/registration-requests/{registrationId}")
	fun getRegistration(
		@PathVariable registrationId: Long
	): ResponseEntity<GlobalResponse> = GlobalResponse.ok(adminVisionQueryService.getRegistration(registrationId))

	// 사진 part가 없거나 multipart 형식이 아니면 엑셀 업로드용 처리기가 아니라 vision 오류 코드로 응답한다.
	@ExceptionHandler(MultipartException::class, MissingServletRequestPartException::class)
	private fun handleInvalidUpload(): ResponseEntity<GlobalResponse> = GlobalResponse.error(VisionException(VisionExceptionCode.PHOTO_REQUIRED))

	private fun requiredAdminId(): Long = SecurityContextUtil.getAdminUserIdByContext()
		.orElseThrow { UserException(UserExceptionCode.REQUIRED_USER_ID) }

	companion object {
		// 다른 admin 삭제 응답(AdminResultResponse.of)과 같은 형식
		private val RESPONSE_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	}
}
