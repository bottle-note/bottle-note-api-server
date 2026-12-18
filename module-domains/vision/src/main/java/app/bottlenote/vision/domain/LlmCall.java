package app.bottlenote.vision.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Map;

/**
 * 분석 기록에 남기는 LLM 호출 한 건. vision_analyses.llm_calls의 원소와 같은 형태다.
 *
 * <p>단계 이름은 문자열로 둔다. 이후 버전이 새 단계를 남긴 뒤 되돌려도 기록을 읽을 수 있게 하려는 것이다. 같은 이유로 모르는 속성은 건너뛴다.
 *
 * @param elapsedMs 같은 단계 기록의 소요 시간. 찾지 못하면 비어 있다
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LlmCall(
    String stage,
    String model,
    String promptVersion,
    String instructions,
    Map<String, String> options,
    String choice,
    Map<String, Double> probabilities,
    Double confidence,
    String output,
    String failure,
    long inputTokens,
    long outputTokens,
    Long elapsedMs) {}
