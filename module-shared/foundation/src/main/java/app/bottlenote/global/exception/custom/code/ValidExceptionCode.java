package app.bottlenote.global.exception.custom.code;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
@Getter
public enum ValidExceptionCode implements ExceptionCode {

  // COMMON
  TYPE_MISMATCH(HttpStatus.BAD_REQUEST, "잘못된 타입입니다."),
  REQUIRED_PARAMETER_MISSING(HttpStatus.BAD_REQUEST, "필수 요청 파라미터가 누락되었습니다."),
  RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청하신 경로를 찾을 수 없습니다."),
  JSON_PASSING_FAILED(HttpStatus.BAD_REQUEST, "JSON 파싱에 실패했습니다."),
  UNSUPPORTED_CONTENT_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type입니다."),
  UNKNOWN_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "알 수 없는 오류가 추가적인 문의가 필요합니다."),
  JWT_TOKEN_EXCEPTION(HttpStatus.UNAUTHORIZED, "JWT 토큰 관련 예외가 발생했습니다."),
  AWS_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "AWS 관련 오류가 발생했습니다. infra 팀에 문의해주세요."),
  CONTENT_NOT_BLANK(HttpStatus.BAD_REQUEST, "공백입니다. 내용을 입력해주세요."),
  CONTENT_NOT_EMPTY(HttpStatus.BAD_REQUEST, "null입니다. 내용을 입력해주세요."),
  TITLE_NOT_EMPTY(HttpStatus.BAD_REQUEST, "null입니다. 타이틀(제목)을 입력해주세요."),
  BULK_REORDER_IDS_REQUIRED(HttpStatus.BAD_REQUEST, "정렬할 ID 목록은 필수입니다."),
  BULK_REORDER_IDS_MAX_SIZE(HttpStatus.BAD_REQUEST, "정렬할 ID는 최대 100개까지 요청할 수 있습니다."),
  BULK_REORDER_ID_REQUIRED(HttpStatus.BAD_REQUEST, "정렬할 ID는 null일 수 없습니다."),
  BULK_REORDER_ID_MINIMUM(HttpStatus.BAD_REQUEST, "정렬할 ID는 1 이상이어야 합니다."),

  // EXTERNAL
  DEVICE_TOKEN_REQUIRED(HttpStatus.BAD_REQUEST, "디바이스 토큰은 필수입니다."),
  KAKAO_ACCESS_TOKEN_REQUIRED(HttpStatus.BAD_REQUEST, "카카오 액세스 토큰은 필수입니다."),
  TOKEN_REQUIRED(HttpStatus.BAD_REQUEST, "토큰은 필수입니다."),
  PLATFORM_REQUIRED(HttpStatus.BAD_REQUEST, "플랫폼은 필수입니다."),

  // ALCOHOL
  ALCOHOL_BULK_ROWS_REQUIRED(HttpStatus.BAD_REQUEST, "등록할 알코올 목록은 필수입니다."),
  ALCOHOL_BULK_ROWS_MAX_SIZE(HttpStatus.BAD_REQUEST, "알코올은 한 번에 최대 1,000개까지 등록할 수 있습니다."),
  ALCOHOL_BULK_ROW_REQUIRED(HttpStatus.BAD_REQUEST, "알코올 행은 null일 수 없습니다."),
  ALCOHOL_ID_REQUIRED(HttpStatus.BAD_REQUEST, "알코올 식별자는 필수입니다."),
  ALCOHOL_ID_MINIMUM(HttpStatus.BAD_REQUEST, "알코올 식별자는 최소 1 이상 이어야 합니다."),
  ALCOHOL_MERGE_BASE_REQUIRED(HttpStatus.BAD_REQUEST, "기준 위스키는 필수입니다."),
  ALCOHOL_MERGE_DUPLICATES_REQUIRED(HttpStatus.BAD_REQUEST, "병합할 위스키는 필수입니다."),
  ALCOHOL_MERGE_DUPLICATES_SIZE(HttpStatus.BAD_REQUEST, "병합할 위스키는 1개 이상 10개 이하여야 합니다."),
  ALCOHOL_MERGE_DUPLICATES_NOT_UNIQUE(HttpStatus.BAD_REQUEST, "병합할 위스키 목록에 같은 위스키가 두 번 들어 있습니다."),
  ALCOHOL_MERGE_LOG_PAGE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 번호는 0 이상이어야 합니다."),
  ALCOHOL_MERGE_LOG_SIZE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 1 이상이어야 합니다."),
  ALCOHOL_MERGE_LOG_SIZE_MAXIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 100 이하여야 합니다."),
  ALCOHOL_ATTRIBUTE_GROUP_INVALID_VALUE(HttpStatus.BAD_REQUEST, "속성 그룹 입력값이 올바르지 않습니다."),
  ALCOHOL_ATTRIBUTE_INVALID_VALUE(HttpStatus.BAD_REQUEST, "속성 값이 비어 있거나 입력 형식에 맞지 않습니다."),
  ALCOHOL_ATTRIBUTE_INVALID_RULE(HttpStatus.BAD_REQUEST, "STRING 속성의 허용값 목록 또는 정규식이 올바르지 않습니다."),
  INVALID_EXPORT_COUNTRY_PATTERN(HttpStatus.BAD_REQUEST, "수출국 코드는 영문 대문자 2자리입니다."),
  ALCOHOL_ATTRIBUTE_GROUP_IDS_SIZE_INVALID(HttpStatus.BAD_REQUEST, "그룹 ID는 최대 100개까지 검색할 수 있습니다."),
  ALCOHOL_ATTRIBUTE_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "속성 표시명은 필수입니다."),
  ALCOHOL_ATTRIBUTE_OPERATOR_REQUIRED(HttpStatus.BAD_REQUEST, "속성 비교 조건은 필수입니다."),
  ALCOHOL_ATTRIBUTE_FIELD_LENGTH_INVALID(HttpStatus.BAD_REQUEST, "속성 필드의 최대 길이를 초과했습니다."),
  ALCOHOL_ATTRIBUTE_BATCH_SIZE_INVALID(HttpStatus.BAD_REQUEST, "한 번에 1~500개까지 요청할 수 있습니다."),
  ALCOHOL_ATTRIBUTE_ITEM_REQUIRED(HttpStatus.BAD_REQUEST, "벌크 요청 항목은 null일 수 없습니다."),
  ALCOHOL_ATTRIBUTE_ID_INVALID(HttpStatus.BAD_REQUEST, "속성 ID는 1 이상이어야 합니다."),
  ALCOHOL_ATTRIBUTE_KEY_INVALID(
      HttpStatus.BAD_REQUEST, "속성 키는 영문 소문자로 시작하며 소문자·숫자·밑줄 64자 이내여야 합니다."),
  ALCOHOL_ATTRIBUTE_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "속성 항목은 필수입니다."),
  ALCOHOL_ATTRIBUTE_TYPE_REQUIRED(HttpStatus.BAD_REQUEST, "속성 분류는 필수입니다."),
  ALCOHOL_ATTRIBUTE_DATATYPE_REQUIRED(HttpStatus.BAD_REQUEST, "속성 값 형식은 필수입니다."),
  ALCOHOL_ATTRIBUTE_VALUE_REQUIRED(HttpStatus.BAD_REQUEST, "속성 값은 필수입니다."),
  ALCOHOL_ATTRIBUTE_IDS_REQUIRED(HttpStatus.BAD_REQUEST, "속성 ID 목록은 필수입니다."),
  ALCOHOL_ATTRIBUTE_ID_REQUIRED(HttpStatus.BAD_REQUEST, "속성 ID는 null일 수 없습니다."),

  // DISTILLERY
  DISTILLERY_KOR_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "증류소 한글 이름은 필수입니다."),
  DISTILLERY_ENG_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "증류소 영문 이름은 필수입니다."),
  DISTILLERY_SORT_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "정렬 순서는 필수입니다."),
  DISTILLERY_SORT_ORDER_MINIMUM(HttpStatus.BAD_REQUEST, "정렬 순서는 0 이상이어야 합니다."),

  // PICK,
  PICK_ID_REQUIRED(HttpStatus.BAD_REQUEST, "픽 식별자는 필수입니다."),
  IS_PICKED_REQUIRED(HttpStatus.BAD_REQUEST, "픽 여부는 필수입니다."),

  // REVIEW REPLY,
  REQUIRED_REVIEW_REPLY_CONTENT(HttpStatus.BAD_REQUEST, "댓글 내용은 필수 입력값입니다."),
  CONTENT_IS_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "댓글 내용은 1자 이상 500자 이하로 작성해주세요."),

  // REVIEW
  REVIEW_ID_REQUIRED(HttpStatus.BAD_REQUEST, "reviewId(식별자)는 필수입니다."),
  REVIEW_DISPLAY_STATUS_NOT_EMPTY(HttpStatus.BAD_REQUEST, "리뷰 공개/비공개상태는 필수입니다."),
  REVIEW_ID_MINIMUM(HttpStatus.BAD_REQUEST, "리뷰 식별자는 최소 1 이상이어야 합니다."),
  REVIEW_IMAGE_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "리뷰 이미지 Order 값은 필수입니다"),
  REVIEW_IMAGE_URL_REQUIRED(HttpStatus.BAD_REQUEST, "리뷰 이미지 URL은 필수입니다"),
  REVIEW_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST, "리뷰 내용은 필수입니다."),
  REVIEW_CONTENT_MAXIMUM(HttpStatus.BAD_REQUEST, "리뷰 내용의 최대 글자수를 초과했습니다."),
  ADMIN_REVIEW_PAGE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 번호는 0 이상이어야 합니다."),
  ADMIN_REVIEW_SIZE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 1 이상이어야 합니다."),
  ADMIN_REVIEW_SIZE_MAXIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 최대 100입니다."),
  ADMIN_BEST_REVIEW_LOG_PAGE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 번호는 0 이상이어야 합니다."),
  ADMIN_BEST_REVIEW_LOG_SIZE_MINIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 1 이상이어야 합니다."),
  ADMIN_BEST_REVIEW_LOG_SIZE_MAXIMUM(HttpStatus.BAD_REQUEST, "페이지 크기는 최대 100입니다."),
  PRICE_MINIMUM(HttpStatus.BAD_REQUEST, "가격은 0원 이상이어야 합니다."),
  PRICE_MAXIMUM(HttpStatus.BAD_REQUEST, "입력할 수 있는 가격의 범위가 아닙니다."),
  INVALID_ZIP_CODE_PATTERN(HttpStatus.BAD_REQUEST, "우편번호는 숫자 5자리 형식입니다."),

  // FOLLOW,
  IS_NO_USER_ID_TO_FOLLOW(HttpStatus.BAD_REQUEST, "팔로우 할 유저의 아이디가 없습니다."),
  SELECT_FOLLOWING_OR_UNFOLLOW(HttpStatus.BAD_REQUEST, "FOLLOWING, UNFOLLOW 중 하나를 선택해주세요."),

  // LIKE,
  LIKE_STATUS_IS_REQUIRED(HttpStatus.BAD_REQUEST, "status는 필수입니다.(LIKE,DISLIKE)"),

  // RATING
  RATING_REQUIRED(HttpStatus.BAD_REQUEST, "별점은 필수입니다."),
  EXPLORE_RATING_INVALID(
      HttpStatus.BAD_REQUEST, "둘러보기 별점 범위는 0.5 이상 5.0 이하의 0.5 단위이며 하한이 상한보다 클 수 없습니다."),

  // USER,
  REQUIRED_USER_ID(HttpStatus.BAD_REQUEST, "유저 아이디는 필수입니다."),
  REQUIRED_GUEST_CODE(HttpStatus.BAD_REQUEST, "게스트 코드는 필수입니다."),
  NICKNAME_PATTERN_NOT_VALID(HttpStatus.BAD_REQUEST, "닉네임은 2~11자의 한글, 영문, 숫자만 가능합니다."),
  EMAIL_PATTERN_NOT_VALID(HttpStatus.BAD_REQUEST, "올바른 이메일형식이 아닙니다."),
  SOCIAL_TYPE_REQUIRED(HttpStatus.BAD_REQUEST, "로그인 및 회원가입에 필요한 소셜타입이 없습니다."),
  AGE_MINIMUM(HttpStatus.BAD_REQUEST, "나이는 0 이상 이어야 합니다."),
  EMAIL_NOT_BLANK(HttpStatus.BAD_REQUEST, "이메일은 필수입니다."),
  NICKNAME_NOT_BLANK(HttpStatus.BAD_REQUEST, "닉네임은 필수입니다."),
  EMAIL_IS_REQUIRED(HttpStatus.BAD_REQUEST, "이메일은 필수입니다."),
  USER_EMAIL_NOT_VALID(HttpStatus.BAD_REQUEST, "올바른 이메일 형식이 아닙니다."),
  PASSWORD_IS_REQUIRED(HttpStatus.BAD_REQUEST, "비밀번호는 필수입니다."),
  USER_PASSWORD_NOT_VALID(HttpStatus.BAD_REQUEST, "비밀번호는 8자 이상 35자 이하여야 합니다."),

  // AGREEMENT
  AGREEMENTS_REQUIRED(HttpStatus.BAD_REQUEST, "동의 항목은 최소 1개 이상이어야 합니다."),
  AGREEMENT_TYPE_REQUIRED(HttpStatus.BAD_REQUEST, "동의 유형은 필수입니다."),
  AGREEMENT_ACTION_REQUIRED(HttpStatus.BAD_REQUEST, "동의 의사표시는 필수입니다."),
  AGREEMENT_CONTENT_EMPTY(HttpStatus.BAD_REQUEST, "동의 문서 원문은 비어 있을 수 없습니다."),
  AGREEMENT_INPUT_CONTEXT_REQUIRED(HttpStatus.BAD_REQUEST, "동의 선택 맥락은 필수입니다."),

  // NOTIFICATION
  NOTIFICATION_SETTINGS_REQUIRED(HttpStatus.BAD_REQUEST, "변경할 알림 설정은 최소 1개 이상이어야 합니다."),
  NOTIFICATION_SETTING_REQUIRED(HttpStatus.BAD_REQUEST, "알림 설정 항목은 null일 수 없습니다."),
  NOTIFICATION_EVENT_ACTION_REQUIRED(HttpStatus.BAD_REQUEST, "알림 발생 액션은 필수입니다."),
  NOTIFICATION_ENABLED_REQUIRED(HttpStatus.BAD_REQUEST, "알림 수신 여부는 필수입니다."),

  // REPORT,
  REPORT_TARGET_USER_ID_REQUIRED(HttpStatus.BAD_REQUEST, "신고 대상자 아이디는 필수입니다."),
  REPORT_TARGET_REVIEW_ID_REQUIRED(HttpStatus.BAD_REQUEST, "신고 대상 리뷰 아이디는 필수입니다."),
  REPORT_TYPE_NOT_VALID(
      HttpStatus.BAD_REQUEST,
      "신고 타입이 적절하지 않습니다. ( SPAM , INAPPROPRIATE_CONTENT "
          + ",FRAUD ,COPYRIGHT_INFRINGEMENT ,OTHER )"),
  INVALID_REPORT_CONTENT_SIZE(HttpStatus.BAD_REQUEST, "신고 내용은 10자 이상 300자 이내로 작성해주세요."),

  // LOCATION INFO
  STREET_ADDRESS_REQUIRED(HttpStatus.BAD_REQUEST, "도로명 주소는 필수입니다"),

  // HELP
  HELP_TITLE_REQUIRED(HttpStatus.BAD_REQUEST, "문의글 제목은 필수입니다."),
  HELP_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST, "문의글 내용은 필수입니다."),
  REQUIRED_HELP_TYPE(HttpStatus.BAD_REQUEST, "문의 유형은 필수입니다.(WHISKEY, REVIEW, USER, ETC)"),
  HELP_IMAGE_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "문의 이미지 순서는 필수입니다."),
  HELP_IMAGE_URL_REQUIRED(HttpStatus.BAD_REQUEST, "문의 이미지 URL은 필수입니다."),
  CONTACT_NOT_EMPTY(HttpStatus.BAD_REQUEST, "연락처는 필수입니다."),
  REQUIRED_CONTACT_TYPE(HttpStatus.BAD_REQUEST, "비즈니스 문의 유형은 필수입니다."),

  // BANNER
  BANNER_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "배너명은 필수입니다."),
  INVALID_HEX_COLOR_FORMAT(HttpStatus.BAD_REQUEST, "HEX 색상 형식이 올바르지 않습니다."),
  BANNER_DESCRIPTION_MAX_SIZE(HttpStatus.BAD_REQUEST, "배너 설명은 최대 50자까지 가능합니다."),
  BANNER_IMAGE_URL_REQUIRED(HttpStatus.BAD_REQUEST, "이미지 URL은 필수입니다."),
  BANNER_TYPE_REQUIRED(HttpStatus.BAD_REQUEST, "배너 유형은 필수입니다."),
  BANNER_SORT_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "정렬 순서는 필수입니다."),
  BANNER_SORT_ORDER_MINIMUM(HttpStatus.BAD_REQUEST, "정렬 순서는 0 이상이어야 합니다."),
  BANNER_IS_ACTIVE_REQUIRED(HttpStatus.BAD_REQUEST, "활성화 상태는 필수입니다."),
  BANNER_POSTER_URL_MAX_SIZE(HttpStatus.BAD_REQUEST, "포스터 URL은 최대 500자까지 가능합니다."),

  // CURATION
  CURATION_SPEC_ID_REQUIRED(HttpStatus.BAD_REQUEST, "큐레이션 스펙 ID는 필수입니다."),
  CURATION_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "큐레이션 이름은 필수입니다."),
  CURATION_IMAGE_URLS_REQUIRED(HttpStatus.BAD_REQUEST, "큐레이션 이미지는 최소 1개 이상이어야 합니다."),
  CURATION_IMAGE_URLS_MAX_SIZE(HttpStatus.BAD_REQUEST, "큐레이션 이미지는 최대 3개까지 등록할 수 있습니다."),
  CURATION_DISPLAY_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "노출 순서는 필수입니다."),
  CURATION_IS_ACTIVE_REQUIRED(HttpStatus.BAD_REQUEST, "활성화 상태는 필수입니다."),
  CURATION_PAYLOAD_REQUIRED(HttpStatus.BAD_REQUEST, "payload는 필수입니다."),
  CURATION_CODE_REQUIRED(HttpStatus.BAD_REQUEST, "큐레이션 스펙 코드는 최소 1개 이상이어야 합니다."),

  // REGION
  REGION_KOR_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "지역 한글명은 필수입니다."),
  REGION_ENG_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "지역 영문명은 필수입니다."),
  REGION_SORT_ORDER_REQUIRED(HttpStatus.BAD_REQUEST, "정렬 순서는 필수입니다."),
  REGION_SORT_ORDER_MINIMUM(HttpStatus.BAD_REQUEST, "정렬 순서는 0 이상이어야 합니다."),
  INVALID_REQUEST_VALUE(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),

  // AGENT
  AGENT_KEY_REQUIRED(HttpStatus.BAD_REQUEST, "에이전트 키는 필수입니다."),

  // ACCESS CONTROL
  ACCESS_CONTROL_IP_REQUIRED(HttpStatus.BAD_REQUEST, "IP 주소는 필수입니다."),
  ACCESS_CONTROL_BAN_TTL_MINIMUM(HttpStatus.BAD_REQUEST, "ban TTL은 1초 이상이어야 합니다."),
  ACCESS_CONTROL_BAN_TTL_MAXIMUM(HttpStatus.BAD_REQUEST, "ban TTL은 30일(2592000초) 이하여야 합니다."),
  ACCESS_CONTROL_BAN_REASON_MAX_SIZE(HttpStatus.BAD_REQUEST, "ban 사유는 최대 200자까지 가능합니다."),
  ACCESS_CONTROL_SIGNAL_ENDPOINT_QUERY_FORBIDDEN(
      HttpStatus.BAD_REQUEST, "보안 신호의 endpoint에는 쿼리 문자열을 넣을 수 없습니다."),

  // TASTING TAG GROUP
  TASTING_TAG_GROUP_CODE_REQUIRED(HttpStatus.BAD_REQUEST, "맛 그룹 코드는 필수입니다."),
  TASTING_TAG_GROUP_NAME_REQUIRED(HttpStatus.BAD_REQUEST, "맛 그룹 이름은 필수입니다."),
  TASTING_TAG_GROUP_TAG_IDS_REQUIRED(HttpStatus.BAD_REQUEST, "맛 그룹에 연결할 태그 ID 목록은 필수입니다."),
  TASTING_TAG_GROUP_TAG_ID_REQUIRED(HttpStatus.BAD_REQUEST, "태그 ID는 null일 수 없습니다."),
  TASTING_TAG_GROUP_ROLE_REQUIRED(HttpStatus.BAD_REQUEST, "태그 역할은 필수입니다.");

  private final HttpStatus httpStatus;
  private String message;

  public ValidExceptionCode message(String errorMessage) {
    this.message = errorMessage;
    return this;
  }

  public void appendMessage(String s) {
    this.message += s;
  }
}
