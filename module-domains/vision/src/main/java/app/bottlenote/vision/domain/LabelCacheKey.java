package app.bottlenote.vision.domain;

/**
 * 판독 캐시 키. 모델이나 프롬프트가 바뀌면 같은 사진도 다시 판독한다.
 *
 * @param photoFingerprint 업로드 원본 바이트의 SHA-256
 * @param model 판독에 쓰도록 설정한 모델
 * @param promptVersion 판독 지시문과 출력 스키마의 지문
 */
public record LabelCacheKey(String photoFingerprint, String model, String promptVersion) {}
