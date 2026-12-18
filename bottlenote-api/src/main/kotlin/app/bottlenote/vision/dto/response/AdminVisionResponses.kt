package app.bottlenote.vision.dto.response

import app.bottlenote.vision.constant.PhotoGateChoice
import app.bottlenote.vision.constant.StageOutcome
import app.bottlenote.vision.constant.VerificationStatus
import app.bottlenote.vision.constant.VisionFailureReason
import app.bottlenote.vision.constant.VisionOutcome
import app.bottlenote.vision.constant.VisionStage
import app.bottlenote.vision.domain.BottleLabel
import app.bottlenote.vision.domain.LlmCall
import app.bottlenote.vision.domain.StageRecord
import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal
import java.time.LocalDateTime

@Schema(description = "분석한 주류 또는 후보. 이름은 현재 카탈로그 기준이며 삭제된 주류는 비어 있다.")
data class AdminVisionAlcoholItem(
	@field:Schema(description = "주류 ID") val alcoholId: Long,
	@field:Schema(description = "한글 이름") val korName: String?,
	@field:Schema(description = "영문 이름") val engName: String?
)

@Schema(description = "모델이 판독한 라벨 값")
data class AdminVisionLabelItem(
	@field:Schema(description = "사진에서 주류 병을 확인했는지") val bottle: Boolean,
	@field:Schema(description = "검색 근거가 되는 글자를 읽었는지") val labelLegible: Boolean,
	@field:Schema(description = "영문 이름") val englishName: String,
	@field:Schema(description = "한글 이름") val koreanName: String,
	@field:Schema(description = "라벨에 보이는 문구") val visibleText: String,
	@field:Schema(description = "캐스크 문구") val caskText: String?,
	@field:Schema(description = "에디션 문구") val editionText: String?,
	@field:Schema(description = "빈티지 문구") val vintageText: String?
) {
	companion object {
		@JvmStatic
		fun from(label: BottleLabel?): AdminVisionLabelItem? = label?.let {
			AdminVisionLabelItem(
				bottle = it.bottle(),
				labelLegible = it.labelLegible(),
				englishName = it.englishName(),
				koreanName = it.koreanName(),
				visibleText = it.visibleText(),
				caskText = it.caskText(),
				editionText = it.editionText(),
				vintageText = it.vintageText()
			)
		}
	}
}

@Schema(description = "단계별 결과와 소요 시간")
data class AdminVisionStageItem(
	@field:Schema(description = "분석 단계. 이 버전이 모르는 단계면 null이다", nullable = true) val stage: VisionStage?,
	@field:Schema(description = "단계 결과. 이 버전이 모르는 결과면 null이다", nullable = true) val outcome: StageOutcome?,
	@field:Schema(description = "소요 시간(ms)") val elapsedMs: Long
) {
	companion object {
		@JvmStatic
		fun from(record: StageRecord) = AdminVisionStageItem(record.stage(), record.outcome(), record.elapsedMs())
	}
}

@Schema(description = "라벨 사진 분석 결과. 확정, 후보, 불일치, 판독 불가, 병 아님은 모두 분석이 끝난 정상 응답이다.")
data class AdminVisionAnalysisResponse(
	@field:Schema(description = "분석 기록 ID") val analysisId: Long?,
	@field:Schema(description = "결과 종류") val outcome: VisionOutcome,
	@field:Schema(description = "자동 확정한 주류. outcome이 MATCHED일 때만 있다.") val alcohol: AdminVisionAlcoholItem?,
	@field:Schema(description = "순위대로 나열한 후보. outcome이 CANDIDATES일 때만 있다.") val candidates: List<AdminVisionAlcoholItem>,
	@field:Schema(description = "판독한 라벨 값. 사진 판정에서 끝났으면 비어 있다.") val label: AdminVisionLabelItem?,
	@field:Schema(description = "판독 캐시를 재사용했는지") val labelCacheHit: Boolean,
	@field:Schema(description = "단계별 결과와 소요 시간") val stages: List<AdminVisionStageItem>,
	@field:Schema(description = "전체 소요 시간(ms)") val elapsedMs: Long
)

@Schema(description = "분석 기록 목록의 한 건")
data class AdminVisionAnalysisListItem(
	@field:Schema(description = "분석 기록 ID") val id: Long,
	@field:Schema(description = "결과 종류") val outcome: VisionOutcome,
	@field:Schema(description = "실패 단계. 실패한 분석만 있다.") val failureStage: VisionStage?,
	@field:Schema(description = "실패 사유. 실패한 분석만 있다.") val failureReason: VisionFailureReason?,
	@field:Schema(description = "판독한 라벨 값") val label: AdminVisionLabelItem?,
	@field:Schema(description = "자동 확정한 주류") val alcohol: AdminVisionAlcoholItem?,
	@field:Schema(description = "순위대로 나열한 후보") val candidates: List<AdminVisionAlcoholItem>,
	@field:Schema(description = "전체 소요 시간(ms)") val elapsedMs: Int,
	@field:Schema(description = "분석 시각") val createAt: LocalDateTime?,
	@field:Schema(description = "관리자 정답. 기록하지 않았으면 null", nullable = true) val verification: AdminVisionVerificationItem?
)

@Schema(description = "분석 기록 상세")
data class AdminVisionAnalysisDetailResponse(
	@field:Schema(description = "분석 기록 ID") val id: Long,
	@field:Schema(description = "사진을 볼 수 있는 URL") val photoUrl: String,
	@field:Schema(description = "업로드 원본 바이트의 SHA-256") val photoFingerprint: String,
	@field:Schema(description = "저장한 사진의 크기(byte)") val photoBytes: Int,
	@field:Schema(description = "저장한 사진의 너비(px)") val photoWidth: Int,
	@field:Schema(description = "저장한 사진의 높이(px)") val photoHeight: Int,
	@field:Schema(description = "결과 종류") val outcome: VisionOutcome,
	@field:Schema(description = "실패 단계") val failureStage: VisionStage?,
	@field:Schema(description = "실패 사유") val failureReason: VisionFailureReason?,
	@field:Schema(description = "판독한 라벨 값") val label: AdminVisionLabelItem?,
	@field:Schema(description = "자동 확정한 주류") val alcohol: AdminVisionAlcoholItem?,
	@field:Schema(description = "순위대로 나열한 후보") val candidates: List<AdminVisionAlcoholItem>,
	@field:Schema(description = "사진 판정 선택지") val gateChoice: PhotoGateChoice?,
	@field:Schema(description = "사진 판정 확률") val gateConfidence: BigDecimal?,
	@field:Schema(description = "판독 캐시를 재사용했는지") val labelCacheHit: Boolean,
	@field:Schema(description = "단계별 결과와 소요 시간") val stages: List<AdminVisionStageItem>,
	@field:Schema(description = "판독에 쓴 모델") val model: String?,
	@field:Schema(description = "입력 토큰 수") val inputTokens: Int?,
	@field:Schema(description = "출력 토큰 수") val outputTokens: Int?,
	@field:Schema(description = "전체 소요 시간(ms)") val elapsedMs: Int,
	@field:Schema(description = "분석 시각") val createAt: LocalDateTime?,
	@field:Schema(description = "관리자 정답. 기록하지 않았으면 null", nullable = true) val verification: AdminVisionVerificationItem?
)

@Schema(description = "주류 등록 요청")
data class AdminVisionRegistrationResponse(
	@field:Schema(description = "등록 요청 ID") val id: Long,
	@field:Schema(description = "근거가 된 분석 기록 ID. 분석 기록이 삭제돼도 남는다.") val analysisId: Long,
	@field:Schema(description = "요청 시점에 복사한 라벨 값") val label: AdminVisionLabelItem?,
	@field:Schema(description = "사진을 볼 수 있는 URL") val photoUrl: String,
	@field:Schema(description = "요청 시각") val createAt: LocalDateTime?
)

@Schema(description = "분석이 부른 LLM 호출 한 건의 요청과 응답")
data class AdminVisionLlmCallItem(
	@field:Schema(description = "단계(PHOTO_GATE: 사진 판정, LABEL_READING: 라벨 판독, CANDIDATE_PICK: 후보 고르기)") val stage: String,
	@field:Schema(description = "응답한 모델. 공급자가 응답하지 않았으면 null", nullable = true) val model: String?,
	@field:Schema(description = "지시문(과 출력 스키마)의 SHA-256 앞 16자리", nullable = true) val promptVersion: String?,
	@field:Schema(description = "보낸 지시문", nullable = true) val instructions: String?,
	@field:Schema(description = "선택지 키와 설명. 선택지 질문이 아니면 null", nullable = true) val options: Map<String, String>?,
	@field:Schema(description = "고른 선택지 키", nullable = true) val choice: String?,
	@field:Schema(description = "선택지별 확률", nullable = true) val probabilities: Map<String, Double>?,
	@field:Schema(description = "공급자가 준 신뢰도", nullable = true) val confidence: Double?,
	@field:Schema(description = "구조화 출력 원문(JSON 문자열). 라벨 판독에만 있다", nullable = true) val output: String?,
	@field:Schema(description = "실패 유형과 설명. 성공했으면 null", nullable = true) val failure: String?,
	@field:Schema(description = "입력 토큰") val inputTokens: Long,
	@field:Schema(description = "출력 토큰") val outputTokens: Long,
	@field:Schema(description = "소요 시간(ms)", nullable = true) val elapsedMs: Long?
) {
	companion object {
		@JvmStatic
		fun from(call: LlmCall) = AdminVisionLlmCallItem(
			call.stage(),
			call.model(),
			call.promptVersion(),
			call.instructions(),
			call.options(),
			call.choice(),
			call.probabilities(),
			call.confidence(),
			call.output(),
			call.failure(),
			call.inputTokens(),
			call.outputTokens(),
			call.elapsedMs()
		)
	}
}

@Schema(description = "관리자가 남긴 정답")
data class AdminVisionVerificationItem(
	@field:Schema(description = "정답 상태(ALCOHOL: 정답 주류 지정, NOT_LISTED: 등록 안 된 술, UNUSABLE: 분석에 맞지 않는 사진)") val status: VerificationStatus,
	@field:Schema(description = "정답 주류. status가 ALCOHOL일 때만 있다", nullable = true) val alcohol: AdminVisionAlcoholItem?,
	@field:Schema(description = "정답을 기록한 관리자 ID", nullable = true) val verifiedBy: Long?,
	@field:Schema(description = "정답을 기록한 일시", nullable = true) val verifiedAt: LocalDateTime?
)
