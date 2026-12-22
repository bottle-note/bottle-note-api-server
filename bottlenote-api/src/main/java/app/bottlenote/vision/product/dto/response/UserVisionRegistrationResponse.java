package app.bottlenote.vision.product.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public record UserVisionRegistrationResponse(
    @Schema(description = "접수된 위스키 추가 요청 ID") long registrationId,
    @Schema(description = "근거가 된 분석 ID") long analysisId) {}
