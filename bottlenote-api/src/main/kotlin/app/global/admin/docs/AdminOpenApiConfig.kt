package app.global.admin.docs

import app.global.admin.AdminApi
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.security.SecurityScheme
import io.swagger.v3.oas.models.tags.Tag
import org.springdoc.core.filters.OpenApiMethodFilter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

// admin 앱의 OpenApiConfig를 옮겼다. 최상단 정보와 메뉴는 admin 앱과 같다.
// OpenAPI bean은 product 문서용 하나만 둔다. admin 문서의 OpenAPI는 AdminOpenApiDocs가 직접 만든다.
@Configuration
class AdminOpenApiConfig {

	// product 문서(springdoc 기본 리소스)에서 admin 엔드포인트를 뺀다. 이 필터는 기본 리소스에만 적용된다.
	@Bean
	fun productOpenApiExcludesAdminApi(): OpenApiMethodFilter = OpenApiMethodFilter { method -> !AdminApi.isAdminController(method.declaringClass) }

	companion object {
		// components 하위 이름은 OpenAPI 규칙상 영문 식별자여야 한다.
		const val BEARER_AUTH = "bearerAuth"

		fun adminOpenApi(): OpenAPI = OpenAPI()
			.info(adminApiInfo())
			.tags(MENU)
			.components(securityComponents())

		private fun adminApiInfo(): Info = Info()
			.title("보틀노트 Admin API")
			.version("v1")
			.description(
				"""
				보틀노트 어드민 콘솔이 사용하는 관리자 API입니다.

				모든 응답은 success, code, data, errors, meta를 갖는 공통 형식으로 감싸여 있고, 실제 결과값은 data 안에 담깁니다.

				인증이 필요한 엔드포인트는 로그인 후 발급받은 액세스 토큰을 Authorization 헤더에 "Bearer {토큰}" 형태로 담아 호출합니다.
				""".trimIndent()
			)

		private fun securityComponents(): Components = Components()
			.addSecuritySchemes(
				BEARER_AUTH,
				SecurityScheme()
					.type(SecurityScheme.Type.HTTP)
					.scheme("bearer")
					.bearerFormat("JWT")
					.description("로그인 응답으로 받은 액세스 토큰을 그대로 입력합니다.")
			)

		private fun tag(name: String, description: String): Tag = Tag().name(name).description(description)

		// 사이드바에 나올 메뉴 전체. 선언 순서가 그대로 화면 순서가 된다.
		// 태그의 이름과 설명은 여기에만 적는다. 문서 어노테이션에 설명을 함께 적으면 springdoc이 태그 목록을 다시 정렬해서
		// 이 순서가 깨지고, 같은 이름을 설명만 다르게 선언하면 스펙에 태그가 중복으로 실린다.
		private val MENU: List<Tag>
			get() = listOf(
				tag("인증", "관리자 로그인, 토큰 재발급, 관리자 계정 등록·탈퇴를 처리한다"),
				tag("회원과 리뷰", "가입한 회원과 작성된 리뷰 목록을 검색하고 조회한다"),
				tag("문의", "사용자가 남긴 문의를 조회하고 답변을 등록한다"),
				tag("IP 접근 제어", "IP 차단 상태, 감사 이력, 보안 signal 판정을 관리한다"),
				tag("알코올", "위스키를 조회·등록·수정·삭제하고 엑셀과 JSON으로 일괄 검증·등록한다"),
				tag("생산지", "위스키를 만드는 증류소와 생산 지역을 등록·수정·삭제하고 정렬 순서를 관리한다"),
				tag("테이스팅 태그", "위스키 맛·향 테이스팅 태그를 등록·수정·삭제하고 위스키와의 연결을 관리한다"),
				tag(
					"수입 정보",
					"식약처 수입 원장에서 수집한 수입사와 수입 신고 데이터를 조회하고, 수입사 연결 근거와 BottleNote 위스키 매칭을 관리한다"
				),
				tag("큐레이션", "큐레이션과 큐레이션 스펙을 등록·수정·삭제하고 목록·피드·상세를 조회한다"),
				tag("배너", "앱에 노출되는 배너를 등록·수정·삭제하고 노출 상태와 정렬 순서를 관리한다"),
				tag("캠페인 콘텐츠", "FE가 배포하는 캠페인 콘텐츠의 코드를 등록·관리하고 참여 지표를 조회한다"),
				tag("통계", "방문자 활동과 위스키 지표 시계열을 조회한다"),
				tag("이미지 업로드", "S3에 직접 업로드할 수 있는 presigned URL을 발급한다"),
				tag("라벨 사진 분석", "술병 라벨 사진을 분석해 등록된 주류를 찾고, 분석 기록과 주류 등록 요청을 관리한다")
			)
	}
}
