package app.bottlenote.vision.domain;

import java.util.Optional;

public interface VisionRegistrationRepository {

  VisionRegistration save(VisionRegistration request);

  Optional<VisionRegistration> findByAnalysisId(Long analysisId);

  boolean existsByPhotoObjectKey(String photoObjectKey);
}
