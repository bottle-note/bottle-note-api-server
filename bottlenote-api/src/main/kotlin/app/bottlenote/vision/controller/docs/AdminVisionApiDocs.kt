package app.bottlenote.vision.presentation.docs

import app.bottlenote.global.dto.response.AdminResultResponse
import app.bottlenote.vision.dto.response.AdminVisionAnalysisDetailResponse
import app.bottlenote.vision.dto.response.AdminVisionAnalysisListItem
import app.bottlenote.vision.dto.response.AdminVisionAnalysisResponse
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag

/** 라벨 사진 분석 엔드포인트의 문서 설명. */
object AdminVisionApiDocs {

	@Target(AnnotationTarget.CLASS)
	@Retention(AnnotationRetention.RUNTIME)
	@Tag(name = "라벨 사진 분석")
	annotation class ApiTag

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "라벨 사진 한 장을 분석한다",
		description = """
			multipart의 photo part로 받은 사진 한 장에서 라벨을 읽고 보틀노트에 등록된 주류를 찾습니다.

			분석을 끝낸 결과는 모두 200으로 응답하며 outcome으로 구분합니다.
			MATCHED는 주류를 자동 확정했고(alcohol), CANDIDATES는 순위대로 후보를 남겼고(candidates),
			NO_MATCH는 맞는 주류가 없고, UNREADABLE은 글자를 읽지 못했고, NOT_BOTTLE은 사진에 병이 없습니다.

			분석을 끝내지 못하면 사유에 맞는 오류로 응답합니다.
			사진 형식(PHOTO_UNSUPPORTED_FORMAT, 415)·크기(PHOTO_TOO_LARGE, 413)·해상도(PHOTO_RESOLUTION_EXCEEDED, 413)·디코딩(PHOTO_DECODE_FAILED, 422),
			한도(ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED·ANALYSIS_CALL_LIMIT_EXCEEDED, 429),
			모델 호출(LABEL_READER_NOT_CONFIGURED·LABEL_READER_UNAVAILABLE, 503, LABEL_READER_REJECTED·LABEL_OUTPUT_INVALID, 502),
			저장(PHOTO_STORAGE_FAILED, 503, ANALYSIS_RECORD_FAILED, 500)입니다.

			사진은 JPEG 또는 HEIC·HEIF이고 4MB 이하여야 합니다. 분석을 요청한 관리자는 인증 정보에서 정하며 요청으로 받지 않습니다.
			""",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "분석 결과",
				content = [Content(schema = Schema(implementation = AdminVisionAnalysisResponse::class))]
			),
			ApiResponse(
				responseCode = "400",
				description = "photo part가 없거나 multipart 요청이 아닙니다(PHOTO_REQUIRED).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class Analyze

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 기록 목록을 조회한다",
		description = "최근 분석부터 page(0부터)와 size(1~100, 기본 20)로 나눠 조회합니다. 주류 이름은 현재 카탈로그 기준입니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "분석 기록 목록",
				content = [Content(array = ArraySchema(schema = Schema(implementation = AdminVisionAnalysisListItem::class)))]
			)
		]
	)
	annotation class ListAnalyses

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 기록 상세를 조회한다",
		description = "분석 기록의 판독 값, 단계별 결과, 모델 사용량과 사진을 볼 수 있는 URL을 조회합니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "분석 기록 상세",
				content = [Content(schema = Schema(implementation = AdminVisionAnalysisDetailResponse::class))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록이 없습니다(ANALYSIS_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class GetAnalysis

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 기록을 삭제한다",
		description = """
			분석 기록을 지우고 같은 사진을 쓰는 등록 요청이 없으면 사진 객체도 지웁니다.
			등록 요청이 있으면 기록만 지우고 사진은 남깁니다.
			""",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "삭제 처리 결과",
				content = [Content(schema = Schema(implementation = AdminResultResponse::class))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록이 없습니다(ANALYSIS_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class DeleteAnalysis

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "주류 등록을 요청한다",
		description = """
			주류를 찾지 못한 분석(CANDIDATES, NO_MATCH)에 주류 등록을 요청합니다.
			같은 분석에 다시 요청하면 새로 만들지 않고 기존 요청을 돌려줍니다.
			""",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "등록 요청",
				content = [Content(schema = Schema(implementation = AdminVisionRegistrationResponse::class))]
			),
			ApiResponse(
				responseCode = "400",
				description = "주류를 찾지 못한 분석이 아닙니다(REGISTRATION_NOT_ALLOWED).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록과 기존 요청이 모두 없습니다(ANALYSIS_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class CreateRegistration

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "주류 등록 요청 목록을 조회한다",
		description = "최근 요청부터 page(0부터)와 size(1~100, 기본 20)로 나눠 조회합니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "등록 요청 목록",
				content = [Content(array = ArraySchema(schema = Schema(implementation = AdminVisionRegistrationResponse::class)))]
			)
		]
	)
	annotation class ListRegistrations

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "주류 등록 요청 상세를 조회한다",
		description = "요청 시점에 복사한 라벨 값과 사진 URL을 조회합니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "등록 요청 상세",
				content = [Content(schema = Schema(implementation = AdminVisionRegistrationResponse::class))]
			),
			ApiResponse(
				responseCode = "404",
				description = "등록 요청이 없습니다(REGISTRATION_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class GetRegistration
}
