package app.bottlenote.vision.product.controller;

import static app.bottlenote.global.exception.custom.code.ValidExceptionCode.UNKNOWN_ERROR;

import app.bottlenote.global.data.response.Error;
import app.bottlenote.global.data.response.GlobalResponse;
import app.bottlenote.vision.exception.VisionExceptionCode;
import org.springframework.http.ResponseEntity;

public final class UserVisionErrors {
  private UserVisionErrors() {}

  public static ResponseEntity<GlobalResponse> response(VisionExceptionCode code, Boolean charged) {
    var response = GlobalResponse.error(new Error(code, code.getHttpStatus(), message(code)));
    if (charged != null) {
      response.getBody().getMeta().put("charged", charged);
    }
    return response;
  }

  public static ResponseEntity<GlobalResponse> unknown() {
    return GlobalResponse.error(
        new Error(UNKNOWN_ERROR, UNKNOWN_ERROR.getHttpStatus(), "서버 내부 오류가 발생했습니다."));
  }

  public static String message(VisionExceptionCode code) {
    return switch (code) {
      case ANALYSIS_NOT_FOUND -> "분석 결과를 찾을 수 없어요. 다시 스캔해 주세요.";
      case REGISTRATION_NOT_ALLOWED -> "이 분석 결과로는 위스키 추가를 요청할 수 없어요.";
      case PHOTO_REQUIRED -> "분석할 사진을 선택해 주세요.";
      case PHOTO_SINGLE_REQUIRED -> "사진은 한 번에 한 장만 선택해 주세요.";
      case PHOTO_TOO_LARGE -> "사진 용량을 4MB 이하로 줄여 주세요.";
      case PHOTO_RESOLUTION_EXCEEDED -> "사진 해상도가 너무 높아요. 크기를 줄여 다시 선택해 주세요.";
      case PHOTO_UNSUPPORTED_FORMAT -> "JPEG, HEIC 또는 HEIF 사진을 선택해 주세요.";
      case PHOTO_DECODE_FAILED -> "사진을 열 수 없어요. 다른 사진을 선택해 주세요.";
      case ANALYSIS_CONCURRENCY_LIMIT_EXCEEDED -> "지금 분석 요청이 많아요. 잠시 후 다시 시도해 주세요.";
      case LABEL_READER_NOT_CONFIGURED, LABEL_READER_UNAVAILABLE ->
          "지금 사진을 분석할 수 없어요. 잠시 후 다시 시도해 주세요.";
      case LABEL_READER_REJECTED, LABEL_OUTPUT_INVALID -> "분석을 마치지 못했어요. 라벨이 잘 보이게 다시 찍어 주세요.";
      case PHOTO_STORAGE_FAILED, ANALYSIS_RECORD_FAILED -> "분석 결과를 저장하지 못했어요. 잠시 후 다시 시도해 주세요.";
      default -> code.getMessage();
    };
  }
}
