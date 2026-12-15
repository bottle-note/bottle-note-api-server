package app.bottlenote.vision.repository;

import app.bottlenote.common.annotation.JpaRepositoryImpl;
import app.bottlenote.vision.domain.VisionAnalysis;
import app.bottlenote.vision.domain.VisionAnalysisRepository;
import org.springframework.data.jpa.repository.JpaRepository;

@JpaRepositoryImpl
public interface JpaVisionAnalysisRepository
    extends JpaRepository<VisionAnalysis, Long>, VisionAnalysisRepository {}
