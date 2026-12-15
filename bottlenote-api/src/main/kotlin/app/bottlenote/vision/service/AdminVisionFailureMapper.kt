package app.bottlenote.vision.service

import app.bottlenote.vision.constant.VisionFailureReason
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode

// 실패 사유를 오류 코드로 바꾼다. 사유가 늘면 컴파일이 실패하도록 else 없이 모든 사유를 나열한다.
object AdminVisionFailureMapper {
	fun toException(reason: VisionFailureReason): VisionException = VisionException(codeOf(reason))

	fun codeOf(reason: VisionFailureReason): VisionExceptionCode = when (reason) {
		VisionFailureReason.UNSUPPORTED_FORMAT -> VisionExceptionCode.PHOTO_UNSUPPORTED_FORMAT
		VisionFailureReason.FILE_TOO_LARGE -> VisionExceptionCode.PHOTO_TOO_LARGE
		VisionFailureReason.RESOLUTION_EXCEEDED -> VisionExceptionCode.PHOTO_RESOLUTION_EXCEEDED
		VisionFailureReason.DECODE_FAILED -> VisionExceptionCode.PHOTO_DECODE_FAILED
		VisionFailureReason.CONCURRENCY_LIMIT_EXCEEDED -> VisionExceptionCode.ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED
		VisionFailureReason.CALL_LIMIT_EXCEEDED -> VisionExceptionCode.ANALYSIS_CALL_LIMIT_EXCEEDED
		VisionFailureReason.READER_NOT_CONFIGURED -> VisionExceptionCode.LABEL_READER_NOT_CONFIGURED
		VisionFailureReason.READER_UNAVAILABLE -> VisionExceptionCode.LABEL_READER_UNAVAILABLE
		VisionFailureReason.READER_REJECTED -> VisionExceptionCode.LABEL_READER_REJECTED
		VisionFailureReason.INVALID_LABEL_OUTPUT -> VisionExceptionCode.LABEL_OUTPUT_INVALID
		VisionFailureReason.PHOTO_STORAGE_FAILED -> VisionExceptionCode.PHOTO_STORAGE_FAILED
		VisionFailureReason.RECORD_FAILED -> VisionExceptionCode.ANALYSIS_RECORD_FAILED
	}
}
