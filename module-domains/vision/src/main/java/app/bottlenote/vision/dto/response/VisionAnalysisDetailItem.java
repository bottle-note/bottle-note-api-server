package app.bottlenote.vision.dto.response;

import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.StageRecord;
import app.bottlenote.vision.domain.VisionVerification;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 분석 기록 상세. 사진은 저장소 key만 담으며 조회 URL은 호출하는 앱이 만든다.
 *
 * @param photoFingerprint 업로드 원본 바이트의 SHA-256
 * @param photoObjectKey 다시 인코딩한 사진의 저장소 객체 key
 */
public record VisionAnalysisDetailItem(
    Long id,
    String photoFingerprint,
    String photoObjectKey,
    int photoBytes,
    int photoWidth,
    int photoHeight,
    VisionOutcome outcome,
    VisionStage failureStage,
    VisionFailureReason failureReason,
    BottleLabel label,
    Long matchedAlcoholId,
    List<Long> candidateAlcoholIds,
    PhotoGateChoice gateChoice,
    BigDecimal gateConfidence,
    boolean labelCacheHit,
    List<StageRecord> stages,
    String model,
    Integer inputTokens,
    Integer outputTokens,
    int elapsedMs,
    LocalDateTime createAt,
    VisionVerification verification) {

  public VisionAnalysisDetailItem {
    candidateAlcoholIds =
        candidateAlcoholIds == null ? List.of() : List.copyOf(candidateAlcoholIds);
    stages = stages == null ? List.of() : List.copyOf(stages);
  }
}
