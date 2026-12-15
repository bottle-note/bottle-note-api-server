package app.bottlenote.vision.service;

import static app.bottlenote.vision.fixture.VisionTestPhotos.jpeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.vision.domain.BottleLabel;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.dto.request.VisionAnalysisRequest;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] 분석 기록 삭제")
class VisionAnalysisRecordServiceTest {
  private final VisionPipeline pipeline = new VisionPipeline(null);
  private final VisionRegistrationService registrationService =
      new VisionRegistrationService(pipeline.analyses, pipeline.requests);

  @Test
  @DisplayName("등록 요청이 없는 분석 기록을 지우면 사진 객체도 지운다")
  void 분석_기록과_사진을_지울_수_있다() {
    VisionAnalysis analysis = analyzeNoMatch();

    pipeline.recordService.delete(analysis.getId());

    assertThat(pipeline.analyses.findById(analysis.getId())).isEmpty();
    assertThat(pipeline.storage.find(analysis.getPhotoObjectKey())).isEmpty();
  }

  @Test
  @DisplayName("같은 사진 key를 쓰는 등록 요청이 있으면 기록만 지우고 사진 객체는 남긴다")
  void 등록_요청이_쓰는_사진은_남긴다() {
    VisionAnalysis analysis = analyzeNoMatch();
    registrationService.request(analysis.getId());

    pipeline.recordService.delete(analysis.getId());

    assertThat(pipeline.analyses.findById(analysis.getId())).isEmpty();
    assertThat(pipeline.storage.find(analysis.getPhotoObjectKey())).isPresent();
  }

  @Test
  @DisplayName("사진 객체를 지우지 못해도 기록 삭제는 끝낸다")
  void 사진_삭제_실패는_기록_삭제를_막지_않는다() {
    VisionAnalysis analysis = analyzeNoMatch();
    pipeline.storage.failDeleteWith(FileExceptionCode.DELETE_FAILED);

    pipeline.recordService.delete(analysis.getId());

    assertThat(pipeline.analyses.findById(analysis.getId())).isEmpty();
    assertThat(pipeline.storage.find(analysis.getPhotoObjectKey())).isPresent();
  }

  @Test
  @DisplayName("없는 분석 기록을 지우면 ANALYSIS_NOT_FOUND 예외를 던진다")
  void 없는_기록은_지울_수_없다() {
    assertThatThrownBy(() -> pipeline.recordService.delete(404L))
        .isInstanceOfSatisfying(
            VisionException.class,
            e ->
                assertThat(e.getExceptionCode()).isEqualTo(VisionExceptionCode.ANALYSIS_NOT_FOUND));
  }

  private VisionAnalysis analyzeNoMatch() {
    pipeline.reader.reads(new BottleLabel(true, true, "Unknown Malt", "", "", "", "", ""));
    Long id =
        pipeline
            .service
            .analyze(new VisionAnalysisRequest(1L, jpeg(300, 200)))
            .report()
            .analysisId();
    return pipeline.analyses.findById(id).orElseThrow();
  }
}
