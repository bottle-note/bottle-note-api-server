package app.bottlenote.vision.controller.docs

import app.bottlenote.global.dto.response.AdminResultResponse
import app.bottlenote.vision.dto.response.AdminVisionAnalysisDetailResponse
import app.bottlenote.vision.dto.response.AdminVisionAnalysisListItem
import app.bottlenote.vision.dto.response.AdminVisionAnalysisResponse
import app.bottlenote.vision.dto.response.AdminVisionLlmCallItem
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse
import app.bottlenote.vision.dto.response.AdminVisionVerificationItem
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.media.SchemaProperty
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
	@io.swagger.v3.oas.annotations.parameters.RequestBody(
		required = true,
		content = [
			Content(
				mediaType = "multipart/form-data",
				schemaProperties = [SchemaProperty(name = "photo", schema = Schema(type = "string", format = "binary"))],
				schema = Schema(type = "object", requiredProperties = ["photo"])
			)
		]
	)
	@Operation(
		summary = "라벨 사진 한 장을 분석한다",
		description = """
			multipart의 photo 필드에 담은 사진 한 장(파일은 정확히 한 개)에서 라벨을 읽고 보틀노트에 등록된 주류를 찾습니다.

			분석을 끝낸 결과는 모두 200으로 응답하며 outcome으로 구분합니다.
			MATCHED는 주류를 자동 확정했고(alcohol), CANDIDATES는 순위대로 후보를 남겼고(candidates),
			NO_MATCH는 맞는 주류가 없고, UNREADABLE은 글자를 읽지 못했고, NOT_BOTTLE은 사진에 병이 없습니다.

			분석을 끝내지 못하면 사유에 맞는 오류로 응답합니다.
			사진 형식(PHOTO_UNSUPPORTED_FORMAT, 415)·크기(PHOTO_TOO_LARGE, 413)·해상도(PHOTO_RESOLUTION_EXCEEDED, 413)·디코딩(PHOTO_DECODE_FAILED, 422),
			한도(ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED·ANALYSIS_CALL_LIMIT_EXCEEDED, 429),
			모델 호출(LABEL_READER_NOT_CONFIGURED·LABEL_READER_UNAVAILABLE, 503, LABEL_READER_REJECTED·LABEL_OUTPUT_INVALID, 502),
			저장(PHOTO_STORAGE_FAILED, 503, ANALYSIS_RECORD_FAILED, 500)입니다.

			분석 기록은 모델 호출 실패처럼 전처리 뒤에 끝난 실패도 남으며, 목록과 상세에서 같은 실패 단계와 사유로 조회됩니다.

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
				description = "photo 필드에 사진이 한 장만 있어야 합니다. 사진이 없거나 비었거나 multipart 요청이 아니면 PHOTO_REQUIRED, 두 장 이상이면 PHOTO_SINGLE_REQUIRED입니다.",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "413",
				description = "사진이 4MB를 넘거나(PHOTO_TOO_LARGE) 해상도가 한도를 넘었습니다(PHOTO_RESOLUTION_EXCEEDED).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "415",
				description = "JPEG, HEIC·HEIF가 아닙니다(PHOTO_UNSUPPORTED_FORMAT).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "422",
				description = "사진을 디코딩할 수 없습니다(PHOTO_DECODE_FAILED).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "429",
				description = "동시 실행 한도(ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED)나 관리자별 호출 한도(ANALYSIS_CALL_LIMIT_EXCEEDED)를 넘었습니다.",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "502",
				description = "모델이 요청을 거절했거나(LABEL_READER_REJECTED) 출력을 해석할 수 없습니다(LABEL_OUTPUT_INVALID).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "503",
				description = "모델이 설정되지 않았거나(LABEL_READER_NOT_CONFIGURED) 일시적으로 호출할 수 없거나(LABEL_READER_UNAVAILABLE) 사진을 저장하지 못했습니다(PHOTO_STORAGE_FAILED).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class CreateAnalysis

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 기록 목록을 조회한다",
		description = "최근 분석부터 page(0부터)와 size(1~100, 기본 20)로 나눠 조회합니다. page * size는 2147483647 이하여야 합니다. keyword(100자 이하)를 주면 라벨의 영문 이름, 한글 이름, 보이는 글자 중 하나에 그 말이 들어 있는 기록만 조회하며 대소문자를 가리지 않습니다. outcome을 주면 그 결과의 기록만 조회합니다. 주류 이름은 현재 카탈로그 기준이며 후보는 outcome이 CANDIDATES일 때만 채웁니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "분석 기록 목록",
				content = [Content(array = ArraySchema(schema = Schema(implementation = AdminVisionAnalysisListItem::class)))]
			)
		]
	)
	annotation class SearchAnalyses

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
		summary = "분석이 부른 LLM의 요청과 응답을 조회한다",
		description = "사진 판정, 라벨 판독, 후보 고르기에서 LLM에 보낸 지시문과 선택지, 받은 선택·확률·출력 원문을 호출 순서대로 조회합니다. 판독 캐시를 쓴 분석은 라벨 판독 호출이 없고, 이 기능 이전의 기록은 빈 배열입니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "LLM 호출 목록",
				content = [Content(array = ArraySchema(schema = Schema(implementation = AdminVisionLlmCallItem::class)))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록이 없습니다(ANALYSIS_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class GetLlmCalls

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 결과에 관리자 정답을 기록한다",
		description = "정답 상태를 ALCOHOL(정답 주류 지정), NOT_LISTED(등록 안 된 술), UNUSABLE(분석에 맞지 않는 사진) 중 하나로 기록합니다. ALCOHOL이면 alcoholId가 필요하고, 다른 상태에는 alcoholId를 보내지 않습니다. 이미 있으면 덮어씁니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "기록한 정답",
				content = [Content(schema = Schema(implementation = AdminVisionVerificationItem::class))]
			),
			ApiResponse(
				responseCode = "400",
				description = "상태와 주류 ID의 조합이 맞지 않습니다(VERIFICATION_ALCOHOL_REQUIRED, VERIFICATION_ALCOHOL_NOT_ALLOWED) 또는 요청 값이 잘못되었습니다.",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록이 없거나(ANALYSIS_NOT_FOUND) 정답 주류가 없습니다(VERIFICATION_ALCOHOL_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class Verify

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 결과의 관리자 정답을 지운다",
		description = "기록한 정답을 지웁니다. 정답이 없어도 성공합니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "지운 결과",
				content = [Content(schema = Schema(implementation = AdminResultResponse::class))]
			),
			ApiResponse(
				responseCode = "404",
				description = "분석 기록이 없습니다(ANALYSIS_NOT_FOUND).",
				content = [Content(schema = Schema(ref = "#/components/schemas/ErrorResponse"))]
			)
		]
	)
	annotation class ClearVerification

	@Target(AnnotationTarget.FUNCTION)
	@Retention(AnnotationRetention.RUNTIME)
	@Operation(
		summary = "분석 기록을 삭제한다",
		description = """
			분석 기록을 지우고 같은 사진을 쓰는 등록 요청이 없으면 사진 객체도 지웁니다.
			등록 요청이 있으면 기록만 지우고 사진은 남깁니다.
			객체 정리에 실패해도 분석 기록의 삭제는 확정됩니다. 남은 객체의 key는 서버 로그에 기록합니다.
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
		description = "최근 요청부터 page(0부터)와 size(1~100, 기본 20)로 나눠 조회합니다. keyword(100자 이하)를 주면 라벨의 영문 이름, 한글 이름, 보이는 글자 중 하나에 그 말이 들어 있는 요청만 조회하며 대소문자를 가리지 않습니다.",
		responses = [
			ApiResponse(
				responseCode = "200",
				description = "등록 요청 목록",
				content = [Content(array = ArraySchema(schema = Schema(implementation = AdminVisionRegistrationResponse::class)))]
			)
		]
	)
	annotation class SearchRegistrations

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
