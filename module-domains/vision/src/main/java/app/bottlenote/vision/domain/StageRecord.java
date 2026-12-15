package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.StageOutcome;
import app.bottlenote.vision.constant.VisionStage;

/** 단계 하나의 결과와 소요 시간. vision_analyses.stages의 원소와 같은 형태다. */
public record StageRecord(VisionStage stage, StageOutcome outcome, long elapsedMs) {}
