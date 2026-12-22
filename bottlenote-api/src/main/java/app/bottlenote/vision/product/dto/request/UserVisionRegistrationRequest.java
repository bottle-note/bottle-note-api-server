package app.bottlenote.vision.product.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record UserVisionRegistrationRequest(
    @NotNull @Positive @Schema(description = "본인이 분석한 기록 ID", example = "123") Long analysisId) {}
