package app.bottlenote.vision.service

import app.bottlenote.vision.domain.BottleLabel
import app.bottlenote.vision.domain.CandidateAlcohol
import app.bottlenote.vision.domain.VisionAnalysisResult
import app.bottlenote.vision.dto.response.AdminVisionAlcoholItem
import app.bottlenote.vision.dto.response.AdminVisionAnalysisResponse
import app.bottlenote.vision.dto.response.AdminVisionLabelItem
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse
import app.bottlenote.vision.dto.response.AdminVisionStageItem
import app.bottlenote.vision.dto.response.VisionRegistrationItem
import org.springframework.stereotype.Component

// vision의 결과를 응답으로 바꾸는 일만 한다. 명령 서비스를 부르지 않고 트랜잭션도 두지 않는다.
// 분석을 끝낸 결과는 응답으로, 끝내지 못한 결과는 사유에 맞는 예외로 바꾼다. 모든 결과 종류를 else 없이 나열한다.
@Component
class AdminVisionResultConverter(
	private val photoUrlResolver: AdminVisionPhotoUrlResolver
) {
	fun toAnalysisResponse(result: VisionAnalysisResult): AdminVisionAnalysisResponse = when (result) {
		is VisionAnalysisResult.Matched -> response(result, result.label(), result.alcohol().toItem(), emptyList())
		is VisionAnalysisResult.Candidates -> response(result, result.label(), null, result.candidates().map { it.toItem() })
		is VisionAnalysisResult.NoMatch -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.Unreadable -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.NotBottle -> response(result, result.label(), null, emptyList())
		is VisionAnalysisResult.Failed -> throw AdminVisionFailureMapper.toException(result.reason())
	}

	fun toRegistrationResponse(item: VisionRegistrationItem) = AdminVisionRegistrationResponse(
		id = item.id(),
		analysisId = item.analysisId(),
		label = AdminVisionLabelItem.from(item.label()),
		photoUrl = photoUrlResolver.resolve(item.photoObjectKey()),
		createAt = item.createAt()
	)

	private fun response(
		result: VisionAnalysisResult,
		label: BottleLabel?,
		alcohol: AdminVisionAlcoholItem?,
		candidates: List<AdminVisionAlcoholItem>
	): AdminVisionAnalysisResponse {
		val report = result.report()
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

	private fun CandidateAlcohol.toItem() = AdminVisionAlcoholItem(alcoholId(), korName(), engName())
}
