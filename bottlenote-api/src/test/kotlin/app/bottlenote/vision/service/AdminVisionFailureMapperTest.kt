package app.bottlenote.vision.service

import app.bottlenote.vision.constant.VisionFailureReason
import app.bottlenote.vision.exception.VisionExceptionCode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus

@Tag("unit")
@DisplayName("[unit] [service] 분석 실패 사유의 오류 코드 변환")
class AdminVisionFailureMapperTest {

	@Test
	@DisplayName("모든 실패 사유는 서로 다른 오류 코드로 바뀐다")
	fun everyReasonHasItsOwnCode() {
		val codes = VisionFailureReason.entries.map { AdminVisionFailureMapper.codeOf(it) }

		assertThat(codes).doesNotHaveDuplicates()
	}

	@Test
	@DisplayName("전처리 거절, 한도 초과, 모델 호출 실패, 저장 실패는 사유에 맞는 HTTP 상태로 나간다")
	fun statusByReason() {
		val expected = mapOf(
			VisionFailureReason.UNSUPPORTED_FORMAT to (VisionExceptionCode.PHOTO_UNSUPPORTED_FORMAT to HttpStatus.UNSUPPORTED_MEDIA_TYPE),
			VisionFailureReason.FILE_TOO_LARGE to (VisionExceptionCode.PHOTO_TOO_LARGE to HttpStatus.PAYLOAD_TOO_LARGE),
			VisionFailureReason.RESOLUTION_EXCEEDED to (VisionExceptionCode.PHOTO_RESOLUTION_EXCEEDED to HttpStatus.PAYLOAD_TOO_LARGE),
			VisionFailureReason.DECODE_FAILED to (VisionExceptionCode.PHOTO_DECODE_FAILED to HttpStatus.UNPROCESSABLE_ENTITY),
			VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED to (VisionExceptionCode.ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED to HttpStatus.TOO_MANY_REQUESTS),
			VisionFailureReason.CALL_LIMIT_EXCEEDED to (VisionExceptionCode.ANALYSIS_CALL_LIMIT_EXCEEDED to HttpStatus.TOO_MANY_REQUESTS),
			VisionFailureReason.READER_NOT_CONFIGURED to (VisionExceptionCode.LABEL_READER_NOT_CONFIGURED to HttpStatus.SERVICE_UNAVAILABLE),
			VisionFailureReason.READER_UNAVAILABLE to (VisionExceptionCode.LABEL_READER_UNAVAILABLE to HttpStatus.SERVICE_UNAVAILABLE),
			VisionFailureReason.READER_REJECTED to (VisionExceptionCode.LABEL_READER_REJECTED to HttpStatus.BAD_GATEWAY),
			VisionFailureReason.INVALID_LABEL_OUTPUT to (VisionExceptionCode.LABEL_OUTPUT_INVALID to HttpStatus.BAD_GATEWAY),
			VisionFailureReason.PHOTO_STORAGE_FAILED to (VisionExceptionCode.PHOTO_STORAGE_FAILED to HttpStatus.SERVICE_UNAVAILABLE),
			VisionFailureReason.RECORD_FAILED to (VisionExceptionCode.ANALYSIS_RECORD_FAILED to HttpStatus.INTERNAL_SERVER_ERROR)
		)

		assertThat(expected.keys).containsExactlyInAnyOrderElementsOf(VisionFailureReason.entries)
		expected.forEach { (reason, codeAndStatus) ->
			val exception = AdminVisionFailureMapper.toException(reason)
			assertThat(exception.exceptionCode).describedAs(reason.name).isEqualTo(codeAndStatus.first)
			assertThat(exception.exceptionCode.httpStatus).describedAs(reason.name).isEqualTo(codeAndStatus.second)
		}
	}
}
