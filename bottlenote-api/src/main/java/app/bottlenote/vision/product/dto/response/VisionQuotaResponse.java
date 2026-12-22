package app.bottlenote.vision.product.dto.response;

import app.bottlenote.vision.domain.UserAnalysisAdmission.Quota;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

public record VisionQuotaResponse(
    @Schema(description = "하루 한도(장)", example = "10") int limit,
    @Schema(description = "오늘 차감이 확정된 장수. 전송을 시작한 분석도 포함합니다.", example = "7") int used,
    @Schema(description = "아직 차감 여부가 정해지지 않은 예약 장수", example = "1") int pending,
    @Schema(description = "지금 요청할 수 있는 장수. limit - used - pending", example = "2") int remaining,
    @Schema(description = "다음 한국 시간 자정", example = "2026-12-23T00:00:00+09:00")
        OffsetDateTime resetsAt) {
  public static VisionQuotaResponse from(Quota quota) {
    return new VisionQuotaResponse(
        quota.limit(), quota.used(), quota.pending(), quota.remaining(), quota.resetsAt());
  }
}
