package app.bottlenote.vision.domain;

import java.util.Optional;

/** 분석 사진 객체의 저장소 포트. storage 공개 계약은 이 포트의 구현 한 곳에서만 호출한다. */
public interface VisionPhotoStorage {

  /** 다시 인코딩한 사진을 저장하고 객체 key를 돌려준다. 저장하지 못했으면 비어 있다. */
  Optional<String> store(NormalizedPhoto photo);

  /** 사진 객체를 지운다. 지우지 못했으면 거짓을 돌려주며 남은 key는 구현이 기록한다. */
  boolean delete(String photoKey);
}
