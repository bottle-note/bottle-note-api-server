package app.bottlenote.vision.dto.request;

import java.util.Objects;

/**
 * 라벨 사진 분석 요청.
 *
 * @param adminId 분석을 요청한 관리자. 관리자별 호출 한도를 이 값으로 센다
 * @param photo 업로드한 원본 바이트
 */
public record VisionAnalysisRequest(Long adminId, byte[] photo) {

  public VisionAnalysisRequest {
    Objects.requireNonNull(adminId, "adminId는 필수입니다");
    Objects.requireNonNull(photo, "photo는 필수입니다");
    photo = photo.clone();
  }

  @Override
  public byte[] photo() {
    return photo.clone();
  }

  // 로그에 바이트가 그대로 찍히지 않도록 크기만 남긴다
  @Override
  public String toString() {
    return "VisionAnalysisRequest[adminId=%d, bytes=%d]".formatted(adminId, photo.length);
  }
}
