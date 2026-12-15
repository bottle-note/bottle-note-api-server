package app.bottlenote.vision.controller

import app.bottlenote.global.data.response.GlobalResponse
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException

// handler를 정한 뒤 사진 분석 컨트롤러 안에서 난 업로드 예외를 handler 전 변환과 같은 변환기로 응답한다.
// 이 컨트롤러에만 적용하므로 엑셀 업로드와 product의 처리는 바뀌지 않는다.
@RestControllerAdvice(assignableTypes = [AdminVisionController::class])
@Order(Ordered.HIGHEST_PRECEDENCE)
class AdminVisionExceptionHandler(
	private val uploadFailureTranslator: AdminVisionUploadFailureTranslator
) {
	@ExceptionHandler(MultipartException::class, MissingServletRequestPartException::class)
	fun handleUploadFailure(ex: Exception): ResponseEntity<GlobalResponse> = uploadFailureTranslator.translate(ex)
		?: GlobalResponse.error(VisionException(VisionExceptionCode.PHOTO_REQUIRED))
}
