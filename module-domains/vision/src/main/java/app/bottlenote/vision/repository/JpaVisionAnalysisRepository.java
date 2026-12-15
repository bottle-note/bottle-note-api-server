package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@JpaRepositoryImpl
public interface JpaVisionAnalysisRepository
    extends JpaRepository<VisionAnalysis, Long>, VisionAnalysisRepository {

  @Override
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select analysis from vision_analysis analysis where analysis.id = :id")
  Optional<VisionAnalysis> findByIdForUpdate(@Param("id") Long id);
}
