package app.bottlenote.vision.service

import app.bottlenote.vision.domain.AnalysisReport
import app.bottlenote.vision.domain.CandidateAlcohol
import app.bottlenote.vision.domain.VisionAnalysisResult
import app.bottlenote.vision.dto.request.VisionAnalysisRequest
import app.bottlenote.vision.dto.response.AdminVisionAlcoholItem
import app.bottlenote.vision.dto.response.AdminVisionAnalysisResponse
import app.bottlenote.vision.dto.response.AdminVisionLabelItem
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse
import app.bottlenote.vision.dto.response.AdminVisionStageItem
import org.springframework.stereotype.Component

// 분석, 기록 삭제, 등록 요청은 vision 서비스가 직접 트랜잭션을 정한다. 이 계층에는 트랜잭션이 없어야 하므로 @Service(모든 public 메서드에 @Transactional을 요구하는 규칙 대상) 대신 @Component로 둔다.
// 이 클래스에 @Transactional을 붙이면 모델 호출이 DB 연결을 잡고, 등록 요청의 READ_COMMITTED 격리가 상위 트랜잭션에 묻힌다.
@Component
class AdminVisionAnalysisService(
	private val visionAnalysisService: VisionAnalysisService,
	private val visionAnalysisRecordService: VisionAnalysisRecordService,
	private val visionRegistrationService: VisionRegistrationService,
	private val photoUrlResolver: AdminVisionPhotoUrlResolver
) {
	fun analyze(adminId: Long, photo: ByteArray): AdminVisionAnalysisResponse = toResponse(visionAnalysisService.analyze(VisionAnalysisRequest(adminId, photo)))

	fun delete(analysisId: Long) = visionAnalysisRecordService.delete(analysisId)

	fun requestRegistration(analysisId: Long): AdminVisionRegistrationResponse {
		val item = visionRegistrationService.request(analysisId)
		return AdminVisionRegistrationResponse(
			id = item.id(),
			analysisId = item.analysisId(),
			label = AdminVisionLabelItem.from(item.label()),
			photoUrl = photoUrlResolver.resolve(item.photoObjectKey()),
			createAt = item.createAt()
		)
	}

	// 분석이 끝난 결과는 응답으로, 끝내지 못한 결과는 사유에 맞는 예외로 바꾼다. 모든 결과 종류를 else 없이 나열한다.
	private fun toResponse(result: VisionAnalysisResult): AdminVisionAnalysisResponse = when (result) {
		is VisionAnalysisResult.Matched -> response(result, result.label(), result.alcohol().toResponse(), emptyList())
		is VisionAnalysisResult.Candidates -> response(result, result.label(), null, result.candidates().map { it.toResponse() })
		is VisionAnalysisResult.NoMatch -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.Unreadable -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.NotBottle -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.Failed -> throw AdminVisionFailureMapper.toException(result.reason())
	}

	private fun response(
		result: VisionAnalysisResult,
		label: app.bottlenote.vision.domain.BottleLabel?,
		alcohol: AdminVisionAlcoholItem?,
		candidates: List<AdminVisionAlcoholItem>
	): AdminVisionAnalysisResponse {
		val report: AnalysisReport = result.report()
		return AdminVisionAnalysisResponse(
			analysisId = report.analysisId(),
			outcome = result.outcome(),
			alcohol = alcohol,
			candidates = candidates,
			label = AdminVisionLabelItem.from(label),
			labelCacheHit = report.labelCacheHit(),
			stages = report.stages().map { AdminVisionStageItem.from(it) },
			elapsedMs = report.elapsedMs()
		)
	}

	private fun CandidateAlcohol.toResponse() = AdminVisionAlcoholItem(alcoholId(), korName(), engName())
}
