package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import java.util.List;

/** 라벨 사진 분석 결과. HTTP 상태와 응답 형식은 호출하는 앱이 정한다. */
public sealed interface VisionAnalysisResult {

  AnalysisReport report();

  VisionOutcome outcome();

  /** 기록을 저장한 뒤 분석 기록 ID를 붙인다. */
  VisionAnalysisResult withAnalysisId(Long analysisId);

  /** 첫 후보를 자동 확정했다. */
  record Matched(AnalysisReport report, BottleLabel label, CandidateAlcohol alcohol)
      implements VisionAnalysisResult {
    public VisionOutcome outcome() {
      return VisionOutcome.MATCHED;
    }

    public Matched withAnalysisId(Long analysisId) {
      return new Matched(report.withAnalysisId(analysisId), label, alcohol);
    }
  }

  /** 확정하지 못하고 순위대로 후보를 남겼다. */
  record Candidates(AnalysisReport report, BottleLabel label, List<CandidateAlcohol> candidates)
      implements VisionAnalysisResult {
    public Candidates {
      candidates = List.copyOf(candidates);
    }

    public VisionOutcome outcome() {
      return VisionOutcome.CANDIDATES;
    }

    public Candidates withAnalysisId(Long analysisId) {
      return new Candidates(report.withAnalysisId(analysisId), label, candidates);
    }
  }

  /** 라벨은 읽었으나 맞는 주류가 없다. */
  record NoMatch(AnalysisReport report, BottleLabel label) implements VisionAnalysisResult {
    public VisionOutcome outcome() {
      return VisionOutcome.NO_MATCH;
    }

    public NoMatch withAnalysisId(Long analysisId) {
      return new NoMatch(report.withAnalysisId(analysisId), label);
    }
  }

  /**
   * 검색 단서가 될 글자를 읽지 못했다.
   *
   * @param label 사진 판정에서 끝났으면 비어 있다
   */
  record Unreadable(AnalysisReport report, BottleLabel label) implements VisionAnalysisResult {
    public VisionOutcome outcome() {
      return VisionOutcome.UNREADABLE;
    }

    public Unreadable withAnalysisId(Long analysisId) {
      return new Unreadable(report.withAnalysisId(analysisId), label);
    }
  }

  /**
   * 사진에 주류 병이 없다.
   *
   * @param label 사진 판정에서 끝났으면 비어 있다
   */
  record NotBottle(AnalysisReport report, BottleLabel label) implements VisionAnalysisResult {
    public VisionOutcome outcome() {
      return VisionOutcome.NOT_BOTTLE;
    }

    public NotBottle withAnalysisId(Long analysisId) {
      return new NotBottle(report.withAnalysisId(analysisId), label);
    }
  }

  /** 지정한 단계에서 분석을 끝내지 못했다. */
  record Failed(AnalysisReport report, VisionStage stage, VisionFailureReason reason)
      implements VisionAnalysisResult {
    public VisionOutcome outcome() {
      return VisionOutcome.FAILED;
    }

    public Failed withAnalysisId(Long analysisId) {
      return new Failed(report.withAnalysisId(analysisId), stage, reason);
    }
  }
}
