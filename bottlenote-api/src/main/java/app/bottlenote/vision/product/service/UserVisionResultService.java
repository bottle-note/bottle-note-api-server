package app.bottlenote.vision.product.service;

import app.bottlenote.common.file.ServerFileViewUrlProvider;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse.VisionAlcohol;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse.VisionLabel;
import app.bottlenote.vision.product.repository.VisionAlcoholQueryRepository;
import app.bottlenote.vision.service.VisionAnalysisQueryService;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserVisionResultService {
  private final VisionAnalysisQueryService analyses;
  private final VisionAlcoholQueryRepository alcohols;
  private final ServerFileViewUrlProvider photos;

  @Transactional(readOnly = true)
  public UserVisionAnalysisResponse getDetail(long userId, long analysisId) {
    var row = analyses.getUserDetail(userId, analysisId);
    var ids =
        row.matchedAlcoholId() != null
            ? List.of(row.matchedAlcoholId())
            : Objects.requireNonNullElse(row.candidateAlcoholIds(), List.<Long>of());
    String photoUrl =
        photos.issue(ServerObjectKey.restore("vision/analyses", row.photoObjectKey()));
    var outcome = row.outcome();
    var byId = alcohols.findByIds(ids);
    List<VisionAlcohol> ordered = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
    return new UserVisionAnalysisResponse(
        analysisId,
        outcome.name(),
        outcome == VisionOutcome.MATCHED && !ordered.isEmpty() ? ordered.getFirst() : null,
        outcome == VisionOutcome.CANDIDATES ? ordered : List.of(),
        VisionLabel.from(row.label()),
        outcome.allowsRegistrationRequest() && !row.requested(),
        row.requested(),
        null,
        photoUrl);
  }
}
