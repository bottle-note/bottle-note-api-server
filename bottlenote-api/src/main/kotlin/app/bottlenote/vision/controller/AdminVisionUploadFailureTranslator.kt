package app.bottlenote.vision.controller

import app.bottlenote.global.data.response.GlobalResponse
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode
import app.global.admin.AdminApi
import app.global.admin.AdminPreHandlerFailureTranslator
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException

// 사진 분석 업로드의 경로와 업로드 예외 변환을 vision이 소유한다.
// 크기 초과는 전처리의 4MB 한도와 같은 PHOTO_TOO_LARGE로 응답해 multipart 한도가 어긋나도 오류 형식이 같다.
@Component
class AdminVisionUploadFailureTranslator : AdminPreHandlerFailureTranslator {

	override fun translate(request: HttpServletRequest, ex: Exception): ResponseEntity<GlobalResponse>? {
		if (!isAnalysisUpload(request)) {
			return null
		}
		return translate(ex)
	}

	// handler를 정한 뒤 컨트롤러 안에서 난 업로드 예외도 같은 변환을 쓴다
	fun translate(ex: Exception): ResponseEntity<GlobalResponse>? = when (ex) {
		is MaxUploadSizeExceededException -> error(VisionExceptionCode.PHOTO_TOO_LARGE)
		// multipart가 아닌 본문은 handler를 찾기 전에 Content-Type 불일치로 거절된다
		is HttpMediaTypeNotSupportedException, is MultipartException, is MissingServletRequestPartException -> error(VisionExceptionCode.PHOTO_REQUIRED)
		else -> null
	}

	private fun isAnalysisUpload(request: HttpServletRequest): Boolean = request.method == "POST" &&
		AdminApi.pathWithinMount(AdminApi.pathWithinApplication(request.requestURI, request.contextPath)) == ANALYSIS_PATH

	private fun error(code: VisionExceptionCode) = GlobalResponse.error(VisionException(code))

	companion object {
		const val ANALYSIS_PATH = "/v1/vision/analyses"
	}
}
