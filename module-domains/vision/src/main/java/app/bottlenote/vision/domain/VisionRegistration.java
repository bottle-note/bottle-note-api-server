package app.bottlenote.vision.domain;

import app.bottlenote.common.domain.BaseTimeEntity;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Comment;
import org.hibernate.annotations.Type;

/** 분석에서 주류를 찾지 못했을 때 남기는 등록 요청. 분석 기록이 지워져도 근거가 남도록 라벨 값과 사진 key를 복사해 둔다. */
@Comment("라벨 분석 기반 주류 등록 요청")
@Entity(name = "vision_registration_request")
@Table(name = "vision_registration_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class VisionRegistration extends BaseTimeEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Comment("근거가 된 분석 기록 ID. 분석 기록이 삭제돼도 값은 남는다")
  @Column(name = "analysis_id", nullable = false, updatable = false)
  private Long analysisId;

  @Comment("요청 시점에 복사한 라벨 값")
  @Type(JsonType.class)
  @Column(name = "label", nullable = false, columnDefinition = "json", updatable = false)
  private BottleLabel label;

  @Comment("요청 시점에 분석 기록에서 복사한 사진의 S3 객체 key")
  @Column(name = "photo_object_key", nullable = false, length = 512, updatable = false)
  private String photoObjectKey;

  private VisionRegistration(Long analysisId, BottleLabel label, String photoObjectKey) {
    this.analysisId = analysisId;
    this.label = label;
    this.photoObjectKey = photoObjectKey;
  }

  /** 분석 기록의 라벨 값과 사진 key를 복사한다. 요청할 수 있는 결과인지는 호출 측이 먼저 확인한다. */
  public static VisionRegistration from(VisionAnalysis analysis) {
    return from(VisionRegistrationSource.from(analysis));
  }

  /** 잠금 조회로 읽은 값을 복사한다. 요청할 수 있는 결과인지는 호출 측이 먼저 확인한다. */
  public static VisionRegistration from(VisionRegistrationSource source) {
    return new VisionRegistration(source.analysisId(), source.label(), source.photoObjectKey());
  }
}
