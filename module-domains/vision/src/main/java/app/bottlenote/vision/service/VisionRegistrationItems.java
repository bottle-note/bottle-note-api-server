package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;

/** 등록 요청 엔티티를 응답 값으로 바꾼다. 생성과 조회가 같은 변환을 쓴다. */
final class VisionRegistrationItems {
  private VisionRegistrationItems() {}

  static VisionRegistrationItem from(VisionRegistration registration) {
    return new VisionRegistrationItem(
        registration.getId(),
        registration.getAnalysisId(),
        registration.getLabel(),
        registration.getPhotoObjectKey(),
        registration.getCreateAt());
  }
}
