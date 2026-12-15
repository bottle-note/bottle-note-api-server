package app.bottlenote.vision.dto.response;

import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionRegistration;
import java.time.LocalDateTime;

/**
 * 주류 등록 요청.
 *
 * @param label 요청 시점에 분석 기록에서 복사한 라벨 값
 * @param photoObjectKey 요청 시점에 분석 기록에서 복사한 사진 key
 */
public record VisionRegistrationItem(
    Long id, Long analysisId, BottleLabel label, String photoObjectKey, LocalDateTime createAt) {

  public static VisionRegistrationItem from(VisionRegistration registration) {
    return new VisionRegistrationItem(
        registration.getId(),
        registration.getAnalysisId(),
        registration.getLabel(),
        registration.getPhotoObjectKey(),
        registration.getCreateAt());
  }
}
