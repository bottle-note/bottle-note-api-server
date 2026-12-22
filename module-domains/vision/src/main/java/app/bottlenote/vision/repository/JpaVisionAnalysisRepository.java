package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.LabelKeyword;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistrationSource;
import app.bottlenote.vision.dto.response.UserVisionDetailItem;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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

  // 본인 기록 조건. 감사 주체가 USER이고 ID가 같으며 실패하지 않은 분석만 고른다
  String USER_ANALYSIS_CONDITION =
      " where analysis.id = :analysisId"
          + " and analysis.createPrincipal.type ="
          + " app.bottlenote.common.constant.AuditPrincipalType.USER"
          + " and analysis.createPrincipal.id = :userId"
          + " and analysis.outcome <> app.bottlenote.vision.constant.VisionOutcome.FAILED";

  String USER_COLUMNS =
      "select analysis.id as analysisId, analysis.outcome as outcome,"
          + " analysis.photoObjectKey as photoObjectKey, analysis.label as label";

  interface RegistrationRow {
    Long getAnalysisId();

    VisionOutcome getOutcome();

    String getPhotoObjectKey();

    BottleLabel getLabel();
  }

  interface DetailRow extends RegistrationRow {
    Long getMatchedAlcoholId();

    List<Long> getCandidateAlcoholIds();

    boolean isRequested();
  }

  @Query(
      USER_COLUMNS
          + ", analysis.matchedAlcoholId as matchedAlcoholId, analysis.candidateAlcoholIds as candidateAlcoholIds,"
          + " case when exists (select 1 from vision_registration_request registration"
          + " where registration.analysisId = analysis.id) then true else false end as requested"
          + " from vision_analysis analysis"
          + USER_ANALYSIS_CONDITION)
  Optional<DetailRow> findDetailRow(
      @Param("userId") long userId, @Param("analysisId") long analysisId);

  @Override
  default Optional<UserVisionDetailItem> findUserDetail(long userId, long analysisId) {
    return findDetailRow(userId, analysisId)
        .map(
            row ->
                new UserVisionDetailItem(
                    row.getAnalysisId(),
                    row.getOutcome(),
                    row.getPhotoObjectKey(),
                    row.getLabel(),
                    row.getMatchedAlcoholId(),
                    row.getCandidateAlcoholIds(),
                    row.isRequested()));
  }

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(USER_COLUMNS + " from vision_analysis analysis" + USER_ANALYSIS_CONDITION)
  Optional<RegistrationRow> findRegistrationRowForUpdate(
      @Param("userId") long userId, @Param("analysisId") long analysisId);

  @Override
  default Optional<VisionRegistrationSource> findUserRegistrationSourceForUpdate(
      long userId, long analysisId) {
    return findRegistrationRowForUpdate(userId, analysisId)
        .map(
            row ->
                new VisionRegistrationSource(
                    row.getAnalysisId(),
                    row.getOutcome(),
                    row.getLabel(),
                    row.getPhotoObjectKey()));
  }

  // label은 JSON 컬럼이라 JPQL로 안의 값을 비교할 수 없어 native query를 쓴다
  String SEARCH_CONDITION =
      " from vision_analyses a"
          + " where (:outcome is null or a.outcome = :outcome)"
          + " and (:pattern is null"
          + " or lower(json_unquote(json_extract(a.label, '$.englishName'))) like :pattern escape '!'"
          + " or lower(json_unquote(json_extract(a.label, '$.koreanName'))) like :pattern escape '!'"
          + " or lower(json_unquote(json_extract(a.label, '$.visibleText'))) like :pattern escape '!')";

  @Query(
      value = "select a.*" + SEARCH_CONDITION + " order by a.id desc",
      countQuery = "select count(*)" + SEARCH_CONDITION,
      nativeQuery = true)
  Page<VisionAnalysis> search(
      @Param("pattern") String pattern, @Param("outcome") String outcome, Pageable pageable);

  // 포트에는 Spring Data 타입을 노출하지 않으므로 기본 메서드에서 변환한다
  @Override
  default VisionPage<VisionAnalysis> findPage(
      String keyword, VisionOutcome outcome, int page, int size) {
    Page<VisionAnalysis> found =
        search(
            LabelKeyword.toLikePattern(keyword),
            outcome == null ? null : outcome.name(),
            PageRequest.of(page, size));
    return new VisionPage<>(found.getContent(), page, size, found.getTotalElements());
  }
}
