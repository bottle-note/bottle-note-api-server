package app.bottlenote.vision.domain;

import app.bottlenote.common.domain.BaseTimeEntity;
import app.bottlenote.vision.constant.PhotoGateChoice;
import app.bottlenote.vision.constant.VerificationStatus;
import app.bottlenote.vision.constant.VisionFailureReason;
import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.constant.VisionStage;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.Type;

/** 라벨 사진 분석 기록. 관리자가 올린 사진 한 장의 분석 한 번이 한 행이다. */
@Comment("라벨 사진 분석 기록")
@Entity(name = "vision_analysis")
@Table(name = "vision_analyses")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class VisionAnalysis extends BaseTimeEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Comment("업로드 원본 바이트의 SHA-256(16진수)")
  @Column(name = "photo_fingerprint", nullable = false, columnDefinition = "char(64)")
  private String photoFingerprint;

  @Comment("다시 인코딩한 JPEG의 S3 객체 key")
  @Column(name = "photo_object_key", nullable = false, length = 512)
  private String photoObjectKey;

  @Column(name = "photo_bytes", nullable = false)
  private Integer photoBytes;

  @Column(name = "photo_width", nullable = false)
  private Integer photoWidth;

  @Column(name = "photo_height", nullable = false)
  private Integer photoHeight;

  @Enumerated(EnumType.STRING)
  @Column(name = "outcome", nullable = false, length = 30)
  private VisionOutcome outcome;

  @Enumerated(EnumType.STRING)
  @Column(name = "failure_stage", length = 30)
  private VisionStage failureStage;

  @Enumerated(EnumType.STRING)
  @Column(name = "failure_reason", length = 50)
  private VisionFailureReason failureReason;

  @Column(name = "matched_alcohol_id")
  private Long matchedAlcoholId;

  @Comment("순위대로 나열한 후보 주류 ID 배열")
  @Type(JsonType.class)
  @Column(name = "candidate_alcohol_ids", columnDefinition = "json")
  private List<Long> candidateAlcoholIds;

  @Comment("판독한 라벨 값")
  @Type(JsonType.class)
  @Column(name = "label", columnDefinition = "json")
  private BottleLabel label;

  @Enumerated(EnumType.STRING)
  @Column(name = "gate_choice", length = 30)
  private PhotoGateChoice gateChoice;

  @Column(name = "gate_confidence", precision = 5, scale = 4)
  private BigDecimal gateConfidence;

  @Column(name = "label_cache_hit", nullable = false)
  private boolean labelCacheHit;

  @Comment("단계별 결과와 소요 시간")
  @Type(JsonType.class)
  @Column(name = "stages", nullable = false, columnDefinition = "json")
  private List<StageRecord> stages;

  @Comment("LLM 호출별 요청과 응답")
  @Type(JsonType.class)
  @Column(name = "llm_calls", columnDefinition = "json")
  private List<LlmCall> llmCalls;

  @Comment("관리자 정답 상태")
  @Enumerated(EnumType.STRING)
  @Column(name = "verified_status", length = 30)
  private VerificationStatus verifiedStatus;

  @Comment("관리자가 지정한 정답 주류 ID")
  @Column(name = "verified_alcohol_id")
  private Long verifiedAlcoholId;

  @Comment("정답을 기록한 관리자 ID")
  @Column(name = "verified_by")
  private Long verifiedBy;

  @Comment("정답을 기록한 일시")
  @Column(name = "verified_at")
  private LocalDateTime verifiedAt;

  @Column(name = "model", length = 100)
  private String model;

  @Column(name = "input_tokens")
  private Integer inputTokens;

  @Column(name = "output_tokens")
  private Integer outputTokens;

  @Column(name = "elapsed_ms", nullable = false)
  private Integer elapsedMs;

  /** 관리자 정답을 기록한다. 이미 있으면 덮어쓴다. 상태와 정답 주류의 조합은 호출하는 서비스가 검증한다. */
  public void verify(
      VerificationStatus status, Long alcoholId, Long adminId, LocalDateTime verifiedAt) {
    this.verifiedStatus = status;
    this.verifiedAlcoholId = alcoholId;
    this.verifiedBy = adminId;
    this.verifiedAt = verifiedAt;
  }

  public void clearVerification() {
    this.verifiedStatus = null;
    this.verifiedAlcoholId = null;
    this.verifiedBy = null;
    this.verifiedAt = null;
  }

  /** 관리자 정답. 기록하지 않았으면 비어 있다. */
  public VisionVerification verification() {
    return verifiedStatus == null
        ? null
        : new VisionVerification(verifiedStatus, verifiedAlcoholId, verifiedBy, verifiedAt);
  }
}
