package app.bottlenote.vision.domain;

import java.util.Optional;

public interface VisionAnalysisRepository {

  VisionAnalysis save(VisionAnalysis analysis);

  Optional<VisionAnalysis> findById(Long id);

  /** 등록 요청 생성과 분석 기록 삭제가 같은 사진을 두고 겹치지 않도록 행을 잠그고 읽는다. 트랜잭션 안에서만 호출한다. */
  Optional<VisionAnalysis> findByIdForUpdate(Long id);

  void delete(VisionAnalysis analysis);

  /** 최근 기록부터 페이지 단위로 조회한다. page는 0부터 시작한다. */
  VisionPage<VisionAnalysis> findPage(int page, int size);
}
