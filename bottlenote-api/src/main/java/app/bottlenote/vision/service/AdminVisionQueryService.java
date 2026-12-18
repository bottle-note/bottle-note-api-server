package app.bottlenote.vision.service;

import app.bottlenote.alcohols.facade.AlcoholMatchTargetFacade;
import app.bottlenote.alcohols.facade.payload.AlcoholMatchTargetItem;
import app.bottlenote.global.data.response.GlobalResponse;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionVerification;
import app.bottlenote.vision.dto.response.AdminVisionAlcoholItem;
import app.bottlenote.vision.dto.response.AdminVisionAnalysisDetailResponse;
import app.bottlenote.vision.dto.response.AdminVisionAnalysisListItem;
import app.bottlenote.vision.dto.response.AdminVisionLabelItem;
import app.bottlenote.vision.dto.response.AdminVisionLlmCallItem;
import app.bottlenote.vision.dto.response.AdminVisionRegistrationResponse;
import app.bottlenote.vision.dto.response.AdminVisionStageItem;
import app.bottlenote.vision.dto.response.AdminVisionVerificationItem;
import app.bottlenote.vision.dto.response.VisionAnalysisDetailItem;
import app.bottlenote.vision.dto.response.VisionAnalysisSummaryItem;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 분석 기록과 등록 요청의 Admin 조회. 기록의 주류 ID에 현재 이름을 붙이므로 최종 소유는 admin API를 제공하는 앱이다. 주류 이름은 alcohol의 공개
 * 계약으로만 조회한다. 읽기 전용이며 명령(분석, 삭제, 등록 요청)은 이 클래스를 거치지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AdminVisionQueryService {
  private final VisionAnalysisQueryService visionAnalysisQueryService;
  private final VisionRegistrationQueryService visionRegistrationQueryService;
  private final AlcoholMatchTargetFacade alcoholMatchTargetFacade;
  private final AdminVisionResultConverter resultConverter;
  private final AdminVisionPhotoUrlResolver photoUrlResolver;

  @Transactional(readOnly = true)
  public GlobalResponse searchAnalyses(String keyword, VisionOutcome outcome, int page, int size) {
    VisionPage<VisionAnalysisSummaryItem> found =
        visionAnalysisQueryService.search(keyword, outcome, page, size);
    Map<Long, AlcoholMatchTargetItem> alcohols =
        alcoholsOf(
            found.content().stream()
                .flatMap(
                    item ->
                        Stream.concat(
                            alcoholIds(item.matchedAlcoholId(), item.candidateAlcoholIds()),
                            verifiedAlcoholId(item.verification()))));
    List<AdminVisionAnalysisListItem> items =
        found.content().stream()
            .map(
                item ->
                    new AdminVisionAnalysisListItem(
                        item.id(),
                        item.outcome(),
                        item.failureStage(),
                        item.failureReason(),
                        AdminVisionLabelItem.from(item.label()),
                        alcoholItem(alcohols, item.matchedAlcoholId()),
                        candidateItems(alcohols, item.outcome(), item.candidateAlcoholIds()),
                        item.elapsedMs(),
                        item.createAt(),
                        verificationItem(alcohols, item.verification())))
            .toList();
    return GlobalResponse.fromPage(
        new PageImpl<>(items, PageRequest.of(found.page(), found.size()), found.totalElements()));
  }

  @Transactional(readOnly = true)
  public AdminVisionAnalysisDetailResponse getAnalysis(Long analysisId) {
    VisionAnalysisDetailItem detail = visionAnalysisQueryService.getDetail(analysisId);
    Map<Long, AlcoholMatchTargetItem> alcohols =
        alcoholsOf(
            Stream.concat(
                alcoholIds(detail.matchedAlcoholId(), detail.candidateAlcoholIds()),
                verifiedAlcoholId(detail.verification())));
    return new AdminVisionAnalysisDetailResponse(
        detail.id(),
        photoUrlResolver.resolve(detail.photoObjectKey()),
        detail.photoFingerprint(),
        detail.photoBytes(),
        detail.photoWidth(),
        detail.photoHeight(),
        detail.outcome(),
        detail.failureStage(),
        detail.failureReason(),
        AdminVisionLabelItem.from(detail.label()),
        alcoholItem(alcohols, detail.matchedAlcoholId()),
        candidateItems(alcohols, detail.outcome(), detail.candidateAlcoholIds()),
        detail.gateChoice(),
        detail.gateConfidence(),
        detail.labelCacheHit(),
        detail.stages().stream().map(AdminVisionStageItem::from).toList(),
        detail.model(),
        detail.inputTokens(),
        detail.outputTokens(),
        detail.elapsedMs(),
        detail.createAt(),
        verificationItem(alcohols, detail.verification()));
  }

  @Transactional(readOnly = true)
  public List<AdminVisionLlmCallItem> getLlmCalls(Long analysisId) {
    return visionAnalysisQueryService.getLlmCalls(analysisId).stream()
        .map(AdminVisionLlmCallItem::from)
        .toList();
  }

  @Transactional(readOnly = true)
  public GlobalResponse searchRegistrations(String keyword, int page, int size) {
    var found = visionRegistrationQueryService.search(keyword, page, size);
    List<AdminVisionRegistrationResponse> items =
        found.content().stream().map(resultConverter::toRegistrationResponse).toList();
    return GlobalResponse.fromPage(
        new PageImpl<>(items, PageRequest.of(found.page(), found.size()), found.totalElements()));
  }

  @Transactional(readOnly = true)
  public AdminVisionRegistrationResponse getRegistration(Long registrationId) {
    return resultConverter.toRegistrationResponse(
        visionRegistrationQueryService.getDetail(registrationId));
  }

  // 저장 규칙은 확정 ID를 후보 배열에도 넣는다. 응답에서는 후보를 남긴 CANDIDATES일 때만 후보로 내보낸다
  private static List<AdminVisionAlcoholItem> candidateItems(
      Map<Long, AlcoholMatchTargetItem> alcohols, VisionOutcome outcome, List<Long> candidateIds) {
    if (outcome != VisionOutcome.CANDIDATES) {
      return List.of();
    }
    return candidateIds.stream().map(id -> alcoholItem(alcohols, id)).toList();
  }

  private static AdminVisionAlcoholItem alcoholItem(
      Map<Long, AlcoholMatchTargetItem> alcohols, Long alcoholId) {
    if (alcoholId == null) {
      return null;
    }
    AlcoholMatchTargetItem target = alcohols.get(alcoholId);
    return new AdminVisionAlcoholItem(
        alcoholId,
        target == null ? null : target.korName(),
        target == null ? null : target.engName());
  }

  public static AdminVisionVerificationItem verificationItem(
      Map<Long, AlcoholMatchTargetItem> alcohols, VisionVerification verification) {
    if (verification == null) {
      return null;
    }
    return new AdminVisionVerificationItem(
        verification.status(),
        alcoholItem(alcohols, verification.alcoholId()),
        verification.verifiedBy(),
        verification.verifiedAt());
  }

  /** 정답을 기록한 직후 응답에 쓴다. */
  @Transactional(readOnly = true)
  public AdminVisionVerificationItem verificationItem(VisionVerification verification) {
    return verificationItem(alcoholsOf(verifiedAlcoholId(verification)), verification);
  }

  private static Stream<Long> verifiedAlcoholId(VisionVerification verification) {
    return verification == null || verification.alcoholId() == null
        ? Stream.empty()
        : Stream.of(verification.alcoholId());
  }

  private static Stream<Long> alcoholIds(Long matchedId, List<Long> candidateIds) {
    return Stream.concat(
        matchedId == null ? Stream.empty() : Stream.of(matchedId), candidateIds.stream());
  }

  private Map<Long, AlcoholMatchTargetItem> alcoholsOf(Stream<Long> alcoholIds) {
    List<Long> ids = alcoholIds.distinct().toList();
    if (ids.isEmpty()) {
      return Map.of();
    }
    return alcoholMatchTargetFacade.findAlcoholTargetsByIds(ids).stream()
        .collect(Collectors.toMap(AlcoholMatchTargetItem::alcoholId, item -> item, (a, b) -> a));
  }
}
