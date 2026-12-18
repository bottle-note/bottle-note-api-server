package app.bottlenote.vision.domain;

import java.util.Optional;

public interface VisionRegistrationRepository {

  VisionRegistration save(VisionRegistration request);

  Optional<VisionRegistration> findById(Long id);

  Optional<VisionRegistration> findByAnalysisId(Long analysisId);

  /** 다른 트랜잭션이 커밋한 요청까지 보도록 잠금 읽기로 조회한다. 트랜잭션 안에서만 호출한다. */
  Optional<VisionRegistration> findByAnalysisIdForUpdate(Long analysisId);

  boolean existsByPhotoObjectKey(String photoObjectKey);

  /**
   * 최근 요청부터 페이지 단위로 조회한다. page는 0부터 시작한다.
   *
   * @param keyword 라벨의 영문 이름, 한글 이름, 보이는 글자에 포함된 말. 대소문자를 가리지 않으며 비어 있으면 조건에서 뺀다
   */
  VisionPage<VisionRegistration> findPage(String keyword, int page, int size);
}
