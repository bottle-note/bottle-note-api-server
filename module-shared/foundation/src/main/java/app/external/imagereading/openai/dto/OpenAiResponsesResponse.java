package app.external.imagereading.openai.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** OpenAI POST /v1/responses 응답 본문. 알 수 없는 필드는 무시해 하위 호환 추가에 대비한다. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OpenAiResponsesResponse(
    String id,
    String model,
    String status,
    @JsonProperty("incomplete_details") IncompleteDetails incompleteDetails,
    List<OutputItem> output,
    Usage usage) {

  /**
   * @param type message, reasoning 등. 판독 결과는 message 항목에만 있다
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record OutputItem(String type, List<Content> content) {}

  /**
   * @param type output_text | refusal. refusal이면 판독 실패로 보므로 거부 사유는 읽지 않는다
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Content(String type, String text) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record IncompleteDetails(String reason) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Usage(
      @JsonProperty("input_tokens") Long inputTokens,
      @JsonProperty("output_tokens") Long outputTokens,
      @JsonProperty("total_tokens") Long totalTokens) {}
}
