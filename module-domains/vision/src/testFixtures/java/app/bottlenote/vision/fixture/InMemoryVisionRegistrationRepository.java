package app.bottlenote.vision.fixture;

import app.bottlenote.vision.domain.LabelKeyword;
import app.bottlenote.vision.domain.VisionPage;
import app.bottlenote.vision.domain.VisionRegistration;
import app.bottlenote.vision.domain.VisionRegistrationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

/** 등록 요청 포트의 인메모리 구현. 분석 ID의 유일 제약을 운영 스키마처럼 지킨다. */
public class InMemoryVisionRegistrationRepository implements VisionRegistrationRepository {
  private final List<VisionRegistration> requests = new ArrayList<>();
  private final AtomicLong idGenerator = new AtomicLong(1);

  @Override
  public VisionRegistration save(VisionRegistration request) {
    if (findByAnalysisId(request.getAnalysisId()).isPresent()) {
      throw new DataIntegrityViolationException("uk_vision_registration_requests_analysis");
    }
    ReflectionTestUtils.setField(request, "id", idGenerator.getAndIncrement());
    requests.add(request);
    return request;
  }

  @Override
  public Optional<VisionRegistration> findById(Long id) {
    return requests.stream().filter(r -> r.getId().equals(id)).findFirst();
  }

  @Override
  public VisionPage<VisionRegistration> findPage(String keyword, int page, int size) {
    List<VisionRegistration> newestFirst =
        new ArrayList<>(
            requests.stream()
                .filter(request -> LabelKeyword.matches(request.getLabel(), keyword))
                .toList());
    newestFirst.sort((a, b) -> Long.compare(b.getId(), a.getId()));
    int from = (int) Math.min((long) page * size, newestFirst.size());
    int to = Math.min(from + size, newestFirst.size());
    return new VisionPage<>(newestFirst.subList(from, to), page, size, newestFirst.size());
  }

  @Override
  public Optional<VisionRegistration> findByAnalysisId(Long analysisId) {
    return requests.stream().filter(r -> r.getAnalysisId().equals(analysisId)).findFirst();
  }

  @Override
  public Optional<VisionRegistration> findByAnalysisIdForUpdate(Long analysisId) {
    return findByAnalysisId(analysisId);
  }

  @Override
  public boolean existsByPhotoObjectKey(String photoObjectKey) {
    return requests.stream().anyMatch(r -> r.getPhotoObjectKey().equals(photoObjectKey));
  }

  public int count() {
    return requests.size();
  }
}
