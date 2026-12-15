package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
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
public interface JpaVisionAnalysisRepository
    extends JpaRepository<VisionAnalysis, Long>, VisionAnalysisRepository {

  @Override
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select analysis from vision_analysis analysis where analysis.id = :id")
  Optional<VisionAnalysis> findByIdForUpdate(@Param("id") Long id);

  // 포트에는 Spring Data 타입을 노출하지 않으므로 기본 메서드에서 변환한다
  @Override
  default VisionPage<VisionAnalysis> findPage(int page, int size) {
    Page<VisionAnalysis> found =
        findAll(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    return new VisionPage<>(found.getContent(), page, size, found.getTotalElements());
  }
}
