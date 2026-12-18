package app.bottlenote.vision.domain;

import app.bottlenote.vision.constant.VerificationStatus;
import java.time.LocalDateTime;

/**
 * 관리자가 남긴 정답.
 *
 * @param alcoholId 정답 주류. status가 ALCOHOL일 때만 있다
 * @param verifiedBy 정답을 기록한 관리자
 */
public record VisionVerification(
    VerificationStatus status, Long alcoholId, Long verifiedBy, LocalDateTime verifiedAt) {}
