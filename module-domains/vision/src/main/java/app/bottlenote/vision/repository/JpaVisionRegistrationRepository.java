package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import jakarta.persistence.LockModeType;
import java.util.Optional;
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
}
