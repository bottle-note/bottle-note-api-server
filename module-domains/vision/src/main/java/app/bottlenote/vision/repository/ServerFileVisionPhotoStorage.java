package app.bottlenote.vision.repository;

import app.bottlenote.common.file.ServerFileDeleter;
import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.vision.domain.NormalizedPhoto;
import app.bottlenote.vision.domain.VisionPhotoStorage;
import app.external.media.InputImage;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** storage의 서버 업로드 계약으로 분석 사진을 저장한다. 서버 업로드는 리소스 로그를 남기지 않으므로 key의 기록과 삭제는 vision이 맡는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ServerFileVisionPhotoStorage implements VisionPhotoStorage {
  // 저장과 삭제가 같은 업무 경로를 써야 삭제가 다른 업무의 객체를 지우지 않는다
  static final String PHOTO_ROOT_PATH = "vision/analyses";

  private final ServerFileUploader serverFileUploader;
  private final ServerFileDeleter serverFileDeleter;

  @Override
  public Optional<String> store(NormalizedPhoto photo) {
    try {
      return Optional.of(
          serverFileUploader
              .upload(new ServerUploadRequest(photo.jpeg(), InputImage.JPEG, PHOTO_ROOT_PATH))
              .key()
              .value());
    } catch (FileException e) {
      log.warn("[Vision] 분석 사진을 올리지 못했습니다 code={}", e.getExceptionCode());
      return Optional.empty();
    }
  }

  /** 분석 기록이나 등록 요청에 저장해 둔 key만 받는다. 분석 사진 경로의 서버 업로드 key가 아니면 지우지 않는다. */
  @Override
  public boolean delete(String photoKey) {
    try {
      serverFileDeleter.delete(ServerObjectKey.restore(PHOTO_ROOT_PATH, photoKey));
      return true;
    } catch (FileException e) {
      log.warn("[Vision] 사진 객체를 지우지 못했습니다 key={}, code={}", photoKey, e.getExceptionCode());
      return false;
    }
  }
}
