package app.bottlenote.vision.fixture;

import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.VisionPhotoStorage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 사진 저장소 포트의 인메모리 구현. 저장과 삭제 실패를 주입할 수 있다. */
public class InMemoryVisionPhotoStorage implements VisionPhotoStorage {
  private final Map<String, byte[]> photos = new LinkedHashMap<>();
  private boolean failStore;
  private boolean failDelete;

  @Override
  public Optional<String> store(NormalizedPhoto photo) {
    if (failStore) {
      return Optional.empty();
    }
    String key = "server/vision/analyses/20261215/" + UUID.randomUUID() + ".jpg";
    photos.put(key, photo.jpeg());
    return Optional.of(key);
  }

  @Override
  public boolean delete(String photoKey) {
    if (failDelete) {
      return false;
    }
    photos.remove(photoKey);
    return true;
  }

  public void allowStore() {
    this.failStore = false;
  }

  public void failStore() {
    this.failStore = true;
  }

  public void failDelete() {
    this.failDelete = true;
  }

  public Optional<byte[]> find(String photoKey) {
    return Optional.ofNullable(photos.get(photoKey));
  }

  public int count() {
    return photos.size();
  }
}
