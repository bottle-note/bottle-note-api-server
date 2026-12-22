package app.bottlenote.vision.dto.response;

import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.BottleLabel;
import java.util.List;

public record UserVisionDetailItem(
    long analysisId,
    VisionOutcome outcome,
    String photoObjectKey,
    BottleLabel label,
    Long matchedAlcoholId,
    List<Long> candidateAlcoholIds,
    boolean requested) {}
