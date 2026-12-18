package app.bottlenote.vision.domain;

import java.util.Map;

/**
 * LLM 한 번의 요청과 응답. 분석 기록에 남겨 관리자가 확인하고, 기준값과 지시문을 고치는 근거로 쓴다.
 *
 * @param model 응답한 모델. 공급자가 응답하지 않았으면 비어 있다
 * @param promptVersion 지시문(과 출력 스키마)의 SHA-256 앞 16자리
 * @param instructions 보낸 지시문
 * @param options 선택지 질문의 선택지 키와 설명. 선택지 질문이 아니면 비어 있다
 * @param choice 고른 선택지 키. 선택지 질문이 아니거나 응답이 없으면 비어 있다
 * @param probabilities 선택지별 확률. 선택지 질문이 아니거나 응답이 없으면 비어 있다
 * @param confidence 공급자가 준 신뢰도. 없으면 비어 있다
 * @param output 구조화 출력 원문(JSON). 판독이 아니거나 응답이 없으면 비어 있다
 * @param failure 실패 유형과 설명. 성공했으면 비어 있다
 */
public record LlmExchange(
    String model,
    String promptVersion,
    String instructions,
    Map<String, String> options,
    String choice,
    Map<String, Double> probabilities,
    Double confidence,
    String output,
    String failure) {}
