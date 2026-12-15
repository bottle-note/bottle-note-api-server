package app.bottlenote.vision.domain;

import java.util.Optional;

public interface VisionRegistrationRepository {

  VisionRegistration save(VisionRegistration request);

  Optional<VisionRegistration> findById(Long id);

  Optional<VisionRegistration> findByAnalysisId(Long analysisId);

  /** 다른 트랜잭션이 커밋한 요청까지 보도록 잠금 읽기로 조회한다. 트랜잭션 안에서만 호출한다. */
  Optional<VisionRegistration> findByAnalysisIdForUpdate(Long analysisId);

  boolean existsByPhotoObjectKey(String photoObjectKey);

  /** 최근 요청부터 페이지 단위로 조회한다. page는 0부터 시작한다. */
  VisionPage<VisionRegistration> findPage(int page, int size);
}
