package app.bottlenote.vision.domain;

import java.util.Optional;

public interface VisionAnalysisRepository {

  VisionAnalysis save(VisionAnalysis analysis);

  Optional<VisionAnalysis> findById(Long id);

  void delete(VisionAnalysis analysis);
}
