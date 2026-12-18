package app.bottlenote.vision.domain;

import java.util.List;

/**
 * 분석 한 번의 진행 기록. 업무 판단은 결과 타입으로 하고 이 값은 응답과 기록에만 쓴다.
 *
 * @param analysisId 저장한 분석 기록 ID. 기록하기 전에 끝났거나 기록에 실패했으면 비어 있다
 * @param photoFingerprint 업로드 원본의 SHA-256. 전처리 전에 끝났으면 비어 있다
 * @param gate 사진 판정 결과. 판정하지 않았으면 비어 있다
 * @param labelCacheHit 판독 캐시를 재사용했는지
 * @param model 라벨 판독에 쓴 모델. 판독하지 않았으면 비어 있다
 * @param usage 이번 분석에서 호출한 모델의 토큰 합계
 * @param stages 실행한 단계의 결과와 소요 시간
 * @param llmCalls 호출한 LLM의 요청과 응답
 */
public record AnalysisReport(
    Long analysisId,
    String photoFingerprint,
    PhotoGateVerdict gate,
    boolean labelCacheHit,
    String model,
    ModelUsage usage,
    List<StageRecord> stages,
    List<LlmCall> llmCalls,
    long elapsedMs) {

  public AnalysisReport {
    stages = List.copyOf(stages);
    llmCalls = List.copyOf(llmCalls);
  }

  public AnalysisReport withAnalysisId(Long id) {
    return new AnalysisReport(
        id, photoFingerprint, gate, labelCacheHit, model, usage, stages, llmCalls, elapsedMs);
  }
}
