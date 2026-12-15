package app.global.admin

import app.bottlenote.global.data.response.GlobalResponse
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseEntity

// handler를 정하기 전에 난 예외(multipart 파싱 실패, Content-Type 불일치 등)를 업무별 응답으로 바꾼다.
// 이 시점에는 컨트롤러 advice가 적용되지 않으므로 경로를 소유한 쪽이 구현한다. 처리하지 않을 요청은 null을 돌려준다.
fun interface AdminPreHandlerFailureTranslator {
	fun translate(request: HttpServletRequest, ex: Exception): ResponseEntity<GlobalResponse>?
}
