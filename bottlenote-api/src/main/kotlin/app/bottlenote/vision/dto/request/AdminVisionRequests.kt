package app.bottlenote.vision.dto.request

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotNull

@Schema(description = "주류 등록 요청 생성")
data class AdminVisionRegistrationCreateRequest(
	@field:NotNull
	@field:Schema(description = "등록을 요청할 분석 기록 ID", requiredMode = Schema.RequiredMode.REQUIRED)
	val analysisId: Long?
)

@Schema(description = "분석 기록과 등록 요청 목록의 페이지 조건")
data class AdminVisionPageRequest(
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
