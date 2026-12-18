package app.bottlenote.vision.dto.request

import app.bottlenote.vision.constant.VerificationStatus
import app.bottlenote.vision.constant.VisionOutcome
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size

@Schema(description = "주류 등록 요청 생성")
data class AdminVisionRegistrationCreateRequest(
	@field:NotNull
	@field:Schema(description = "등록을 요청할 분석 기록 ID", requiredMode = Schema.RequiredMode.REQUIRED)
	val analysisId: Long?
)

@Schema(description = "분석 기록 목록의 검색과 페이지 조건")
data class AdminVisionAnalysisSearchRequest(
	@field:Size(max = 100)
	@field:Schema(description = "라벨의 영문 이름, 한글 이름, 보이는 글자에 포함된 말. 대소문자를 가리지 않습니다. 비우면 전체를 조회합니다.")
	val keyword: String? = null,
	@field:Schema(description = "분석 결과. 비우면 모든 결과를 조회합니다.")
	val outcome: VisionOutcome? = null,
	@field:Min(0)
	@field:Schema(description = "0부터 시작하는 페이지 번호", defaultValue = "0")
	val page: Int = 0,
	@field:Min(1)
	@field:Max(100)
	@field:Schema(description = "페이지 크기", defaultValue = "20")
	val size: Int = 20
) {
	// 조회 시작 위치(page * size)가 Int 범위를 넘으면 Spring Data가 조회 전에 예외를 던져 500이 된다
	@get:AssertTrue(message = "page * size가 2147483647을 넘을 수 없습니다.")
	@get:Schema(hidden = true)
	val isOffsetWithinRange: Boolean
		get() = page.toLong() * size <= Int.MAX_VALUE
}

@Schema(description = "등록 요청 목록의 검색과 페이지 조건")
data class AdminVisionRegistrationSearchRequest(
	@field:Size(max = 100)
	@field:Schema(description = "라벨의 영문 이름, 한글 이름, 보이는 글자에 포함된 말. 대소문자를 가리지 않습니다. 비우면 전체를 조회합니다.")
	val keyword: String? = null,
	@field:Min(0)
	@field:Schema(description = "0부터 시작하는 페이지 번호", defaultValue = "0")
	val page: Int = 0,
	@field:Min(1)
	@field:Max(100)
	@field:Schema(description = "페이지 크기", defaultValue = "20")
	val size: Int = 20
) {
	// 조회 시작 위치(page * size)가 Int 범위를 넘으면 Spring Data가 조회 전에 예외를 던져 500이 된다
	@get:AssertTrue(message = "page * size가 2147483647을 넘을 수 없습니다.")
	@get:Schema(hidden = true)
	val isOffsetWithinRange: Boolean
		get() = page.toLong() * size <= Int.MAX_VALUE
}

@Schema(description = "분석 결과의 관리자 정답")
data class AdminVisionVerificationRequest(
	@field:NotNull
	@field:Schema(description = "정답 상태(ALCOHOL, NOT_LISTED, UNUSABLE)", requiredMode = Schema.RequiredMode.REQUIRED)
	val status: VerificationStatus?,
	@field:Schema(description = "정답 주류 ID. status가 ALCOHOL일 때만 보낸다")
	val alcoholId: Long? = null
)
