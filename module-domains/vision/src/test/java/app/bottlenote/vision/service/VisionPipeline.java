package app.bottlenote.vision.service;

import app.bottlenote.alcohols.fixture.FakeAlcoholLabelCandidateFacade;
import app.bottlenote.vision.config.VisionProperties;
import app.bottlenote.vision.fixture.FakeAnalysisAdmission;
import app.bottlenote.vision.fixture.FakeCandidatePicker;
import app.bottlenote.vision.fixture.FakeLabelReader;
import app.bottlenote.vision.fixture.FakePhotoGate;
import app.bottlenote.vision.fixture.FakeVisionTransactionManager;
import app.bottlenote.vision.fixture.InMemoryLabelReadingCache;
import app.bottlenote.vision.fixture.InMemoryVisionAnalysisRepository;
import app.bottlenote.vision.fixture.InMemoryVisionPhotoStorage;
import app.bottlenote.vision.fixture.InMemoryVisionRegistrationRepository;
import app.bottlenote.vision.service.photo.PhotoPreprocessor;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 운영 단계 구현을 Fake·InMemory 포트로 조립한 분석 파이프라인. 테스트마다 새로 만든다. */
final class VisionPipeline {
  final FakeAnalysisAdmission admission = new FakeAnalysisAdmission();
  final InMemoryLabelReadingCache cache = new InMemoryLabelReadingCache();
  final FakePhotoGate gate = new FakePhotoGate();
  final FakeCandidatePicker picker = new FakeCandidatePicker();
  final FakeLabelReader reader = new FakeLabelReader();
  final FakeAlcoholLabelCandidateFacade catalog = new FakeAlcoholLabelCandidateFacade();
  final InMemoryVisionPhotoStorage storage = new InMemoryVisionPhotoStorage();
  final InMemoryVisionAnalysisRepository analyses = new InMemoryVisionAnalysisRepository();
  final InMemoryVisionRegistrationRepository requests = new InMemoryVisionRegistrationRepository();
  final FakeVisionTransactionManager transactionManager = new FakeVisionTransactionManager();
  final VisionAnalysisRecordService recordService =
      new VisionAnalysisRecordService(storage, analyses, requests, transactionManager);
  final VisionAnalysisService service;

  // 가상 스레드라 테스트가 끝나도 JVM 종료를 막지 않는다
  static final ExecutorService GATE_EXECUTOR =
      Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("test-photo-gate-", 0).factory());

  VisionPipeline(Double gateRejectThreshold) {
    VisionProperties properties =
        new VisionProperties(
            new VisionProperties.Limits(2, Duration.ofMinutes(2), 100, Duration.ofDays(1)),
            new VisionProperties.LabelCache(Duration.ofDays(7)),
            gateRejectThreshold == null
                ? VisionProperties.PhotoGate.record()
                : VisionProperties.PhotoGate.gate(gateRejectThreshold),
            new VisionProperties.CandidatePick(true));
    service =
        new VisionAnalysisService(
            admission,
            new PhotoPreprocessor(),
            new LabelReadingStage(cache, gate, reader, properties, GATE_EXECUTOR),
            new LabelMatchingStage(new CandidateLookup(catalog)),
            new CandidatePickStage(picker, properties),
            recordService);
  }
}
