package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.LabelKeyword;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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

  // label은 JSON 컬럼이라 JPQL로 안의 값을 비교할 수 없어 native query를 쓴다
  String SEARCH_CONDITION =
      " from vision_registration_requests r"
          + " where (:pattern is null"
          + " or lower(json_unquote(json_extract(r.label, '$.englishName'))) like :pattern escape '!'"
          + " or lower(json_unquote(json_extract(r.label, '$.koreanName'))) like :pattern escape '!'"
          + " or lower(json_unquote(json_extract(r.label, '$.visibleText'))) like :pattern escape '!')";

  @Query(
      value = "select r.*" + SEARCH_CONDITION + " order by r.id desc",
      countQuery = "select count(*)" + SEARCH_CONDITION,
      nativeQuery = true)
  Page<VisionRegistration> search(@Param("pattern") String pattern, Pageable pageable);

  // 포트에는 Spring Data 타입을 노출하지 않으므로 기본 메서드에서 변환한다
  @Override
  default VisionPage<VisionRegistration> findPage(String keyword, int page, int size) {
    Page<VisionRegistration> found =
        search(LabelKeyword.toLikePattern(keyword), PageRequest.of(page, size));
    return new VisionPage<>(found.getContent(), page, size, found.getTotalElements());
  }
}
