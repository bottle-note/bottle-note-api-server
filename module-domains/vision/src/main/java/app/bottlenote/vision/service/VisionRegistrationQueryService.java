package app.bottlenote.vision.service;

import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import app.bottlenote.vision.dto.response.VisionRegistrationItem;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 등록 요청의 목록과 상세 조회. */
@Service
@RequiredArgsConstructor
public class VisionRegistrationQueryService {
  private final VisionRegistrationRepository visionRegistrationRepository;

  @Transactional(readOnly = true)
  public VisionPage<VisionRegistrationItem> search(String keyword, int page, int size) {
    return visionRegistrationRepository
        .findPage(keyword, page, size)
        .map(VisionRegistrationItems::from);
  }

  @Transactional(readOnly = true)
  public VisionRegistrationItem getDetail(Long registrationId) {
    return visionRegistrationRepository
        .findById(registrationId)
        .map(VisionRegistrationItems::from)
        .orElseThrow(() -> new VisionException(VisionExceptionCode.REGISTRATION_NOT_FOUND));
  }
}
