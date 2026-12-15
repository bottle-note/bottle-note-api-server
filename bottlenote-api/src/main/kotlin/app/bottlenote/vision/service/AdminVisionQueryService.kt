package app.bottlenote.vision.service

import app.bottlenote.alcohols.facade.AlcoholMatchTargetFacade
import app.bottlenote.global.data.response.GlobalResponse
import app.bottlenote.vision.domain.VisionPage
import app.bottlenote.vision.dto.response.AdminVisionAlcoholItem
import app.bottlenote.vision.dto.response.AdminVisionAnalysisDetailResponse
import app.bottlenote.vision.dto.response.AdminVisionAnalysisListItem
import app.bottlenote.vision.dto.response.AdminVisionLabelItem
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse
import app.bottlenote.vision.dto.response.AdminVisionStageItem
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Component

// 분석 기록의 주류 ID에 현재 이름을 붙인다. 이름은 alcohol의 공개 계약으로만 조회하고 alcohol 저장소를 직접 부르지 않는다.
@Component
class AdminVisionQueryService(
	private val visionAnalysisQueryService: VisionAnalysisQueryService,
	private val visionRegistrationQueryService: VisionRegistrationQueryService,
	private val alcoholMatchTargetFacade: AlcoholMatchTargetFacade,
	private val photoUrlResolver: AdminVisionPhotoUrlResolver
) {
	fun searchAnalyses(page: Int, size: Int): GlobalResponse {
		val found = visionAnalysisQueryService.search(page, size)
		val names = namesOf(found.content().flatMap { listOfNotNull(it.matchedAlcoholId()) + it.candidateAlcoholIds() })
		val items = found.content().map { summary ->
			AdminVisionAnalysisListItem(
				id = summary.id(),
				outcome = summary.outcome(),
				failureStage = summary.failureStage(),
				failureReason = summary.failureReason(),
				label = AdminVisionLabelItem.from(summary.label()),
				alcohol = summary.matchedAlcoholId()?.let { names.alcohol(it) },
				candidates = summary.candidateAlcoholIds().map { names.alcohol(it) },
				elapsedMs = summary.elapsedMs(),
				createAt = summary.createAt()
			)
		}
		return pageResponse(items, found)
	}

	fun getAnalysis(analysisId: Long): AdminVisionAnalysisDetailResponse {
		val detail = visionAnalysisQueryService.getDetail(analysisId)
		val names = namesOf(listOfNotNull(detail.matchedAlcoholId()) + detail.candidateAlcoholIds())
		return AdminVisionAnalysisDetailResponse(
			id = detail.id(),
			photoUrl = photoUrlResolver.resolve(detail.photoObjectKey()),
			photoFingerprint = detail.photoFingerprint(),
			photoBytes = detail.photoBytes(),
			photoWidth = detail.photoWidth(),
			photoHeight = detail.photoHeight(),
			outcome = detail.outcome(),
			failureStage = detail.failureStage(),
			failureReason = detail.failureReason(),
			label = AdminVisionLabelItem.from(detail.label()),
			alcohol = detail.matchedAlcoholId()?.let { names.alcohol(it) },
			candidates = detail.candidateAlcoholIds().map { names.alcohol(it) },
			gateChoice = detail.gateChoice(),
			gateConfidence = detail.gateConfidence(),
			labelCacheHit = detail.labelCacheHit(),
			stages = detail.stages().map { AdminVisionStageItem.from(it) },
			model = detail.model(),
			inputTokens = detail.inputTokens(),
			outputTokens = detail.outputTokens(),
			elapsedMs = detail.elapsedMs(),
			createAt = detail.createAt()
		)
	}

	fun searchRegistrations(page: Int, size: Int): GlobalResponse {
		val found = visionRegistrationQueryService.search(page, size)
		return pageResponse(found.content().map { toResponse(it) }, found)
	}

	fun getRegistration(registrationId: Long): AdminVisionRegistrationResponse = toResponse(visionRegistrationQueryService.getDetail(registrationId))

	private fun toResponse(item: app.bottlenote.vision.dto.response.VisionRegistrationItem) = AdminVisionRegistrationResponse(
		id = item.id(),
		analysisId = item.analysisId(),
		label = AdminVisionLabelItem.from(item.label()),
		photoUrl = photoUrlResolver.resolve(item.photoObjectKey()),
		createAt = item.createAt()
	)

	// 기존 Admin 목록처럼 GlobalResponse.fromPage로 meta.page/size/totalElements/totalPages를 채운다
	private fun <T> pageResponse(items: List<T>, found: VisionPage<*>): GlobalResponse = GlobalResponse.fromPage(PageImpl(items, PageRequest.of(found.page(), found.size()), found.totalElements()))

	private fun namesOf(alcoholIds: List<Long>): AlcoholNames = AlcoholNames(
		if (alcoholIds.isEmpty()) {
			emptyMap()
		} else {
			alcoholMatchTargetFacade.findAlcoholTargetsByIds(alcoholIds.distinct()).associateBy { it.alcoholId() }
		}
	)

	private class AlcoholNames(private val targets: Map<Long, app.bottlenote.alcohols.facade.payload.AlcoholMatchTargetItem>) {
		fun alcohol(alcoholId: Long) = AdminVisionAlcoholItem(alcoholId, targets[alcoholId]?.korName(), targets[alcoholId]?.engName())
	}
}
