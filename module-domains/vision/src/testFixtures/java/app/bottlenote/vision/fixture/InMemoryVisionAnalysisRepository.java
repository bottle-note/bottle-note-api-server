package app.bottlenote.vision.fixture;

import app.bottlenote.vision.constant.VisionOutcome;
import app.bottlenote.vision.domain.LabelKeyword;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import app.bottlenote.vision.domain.VisionPage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

/** 분석 기록 포트의 인메모리 구현. 저장 실패는 {@link #failOnSave()}로 주입한다. */
public class InMemoryVisionAnalysisRepository implements VisionAnalysisRepository {
  private final Map<Long, VisionAnalysis> analyses = new LinkedHashMap<>();
  private final AtomicLong idGenerator = new AtomicLong(1);
  private boolean failOnSave;

  @Override
  public VisionAnalysis save(VisionAnalysis analysis) {
    if (failOnSave) {
      throw new DataAccessResourceFailureException("분석 기록 저장 실패를 주입했습니다");
    }
    if (analysis.getId() == null) {
      ReflectionTestUtils.setField(analysis, "id", idGenerator.getAndIncrement());
    }
    analyses.put(analysis.getId(), analysis);
    return analysis;
  }

  @Override
  public Optional<VisionAnalysis> findById(Long id) {
    return Optional.ofNullable(analyses.get(id));
  }

  @Override
  public Optional<VisionAnalysis> findByIdForUpdate(Long id) {
    return findById(id);
  }

  @Override
  public void delete(VisionAnalysis analysis) {
    analyses.remove(analysis.getId());
  }

  @Override
  public VisionPage<VisionAnalysis> findPage(
      String keyword, VisionOutcome outcome, int page, int size) {
    List<VisionAnalysis> newestFirst =
        new ArrayList<>(
            analyses.values().stream()
                .filter(analysis -> outcome == null || analysis.getOutcome() == outcome)
                .filter(analysis -> LabelKeyword.matches(analysis.getLabel(), keyword))
                .toList());
    newestFirst.sort((a, b) -> Long.compare(b.getId(), a.getId()));
    int from = (int) Math.min((long) page * size, newestFirst.size());
    int to = Math.min(from + size, newestFirst.size());
    return new VisionPage<>(newestFirst.subList(from, to), page, size, newestFirst.size());
  }

  public void failOnSave() {
    this.failOnSave = true;
  }

  public List<VisionAnalysis> findAll() {
    return new ArrayList<>(analyses.values());
  }
}
