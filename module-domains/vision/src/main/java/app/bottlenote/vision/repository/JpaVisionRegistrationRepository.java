package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@JpaRepositoryImpl
public interface JpaVisionRegistrationRepository
    extends JpaRepository<VisionRegistration, Long>, VisionRegistrationRepository {

  @Override
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select registration from vision_registration_request registration"
          + " where registration.analysisId = :analysisId")
  Optional<VisionRegistration> findByAnalysisIdForUpdate(@Param("analysisId") Long analysisId);

  // 포트에는 Spring Data 타입을 노출하지 않으므로 기본 메서드에서 변환한다
  @Override
  default VisionPage<VisionRegistration> findPage(int page, int size) {
    Page<VisionRegistration> found =
        findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    return new VisionPage<>(found.getContent(), page, size, found.getTotalElements());
  }
}
