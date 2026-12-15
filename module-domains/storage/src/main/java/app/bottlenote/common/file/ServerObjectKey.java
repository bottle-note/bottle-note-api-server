package app.bottlenote.common.file;

import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_OBJECT_KEY;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_ROOT_PATH;
import static app.bottlenote.common.file.exception.FileExceptionCode.OBJECT_KEY_ROOT_PATH_MISMATCH;
import static app.bottlenote.common.file.exception.FileExceptionCode.UNSUPPORTED_CONTENT_TYPE;

import app.bottlenote.common.file.exception.FileException;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 서버 업로드({@link ServerFileUploader})가 만든 저장소 객체 key. 업로드가 key를 만들 때와 삭제 전에 저장한 문자열을 되살릴 때 같은 규칙을
 * 쓴다. 이 타입의 값은 서버 업로드 형식과 업무 경로 검증을 통과한 key만 담는다.
 *
 * <p>형식은 {@value #SERVER_PREFIX}/{rootPath}/{yyyyMMdd}/{uuid}.{확장자}다. presigned URL 발급의 현행 key는
 * 파일명이 {순번}-{uuid}이고 구형 key는 {순번}-으로 시작하므로 이 형식과 겹치지 않는다.
 */
public final class ServerObjectKey {

  /** presigned URL 발급 key와 구분하려고 서버 업로드 key 앞에 붙이는 경로. */
  public static final String SERVER_PREFIX = "server";

  // server/{rootPath}/{yyyyMMdd}/{uuid}.{확장자}. rootPath는 StorageObjectRules로 따로 검증한다
  private static final Pattern FORMAT =
      Pattern.compile(
          SERVER_PREFIX
              + "/(?<rootPath>.+)/\\d{8}/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}\\.(?<extension>[a-z0-9]+)");

  private final String rootPath;
  private final String value;

  private ServerObjectKey(String rootPath, String value) {
    this.rootPath = rootPath;
    this.value = value;
  }

  /**
   * 업로드할 객체의 새 key를 만든다. 검증을 마친 업로드 요청만 key를 만들도록 패키지 밖에 공개하지 않는다.
   *
   * <p>ValidatedUpload는 누구나 만들 수 있으므로 발급 시점에 경로와 확장자를 다시 검증한다.
   *
   * @throws FileException 경로가 정규화된 업무 경로가 아니면 INVALID_ROOT_PATH, 허용하지 않는 확장자면
   *     UNSUPPORTED_CONTENT_TYPE
   */
  static ServerObjectKey issue(String normalizedRootPath, String extension) {
    if (!StorageObjectRules.validateRootPath(normalizedRootPath).equals(normalizedRootPath)) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    if (extension == null || !StorageObjectRules.ALLOWED_CONTENT_TYPES.containsValue(extension)) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    String key =
        StorageObjectRules.objectKey(
            SERVER_PREFIX + StorageObjectRules.PATH_DELIMITER + normalizedRootPath,
            UUID.randomUUID() + "." + extension);
    return new ServerObjectKey(normalizedRootPath, key);
  }

  /**
   * 저장해 둔 key 문자열을 호출 측 업무 경로의 서버 업로드 key로 되살린다.
   *
   * @param expectedRootPath 호출 측이 업로드할 때 넘긴 업무 경로. 앞뒤 구분자는 지우고 비교한다
   * @param key 서버 업로드가 돌려준 key 문자열
   * @throws FileException 업무 경로가 올바르지 않으면 INVALID_ROOT_PATH, key가 서버 업로드 형식이 아니면
   *     INVALID_OBJECT_KEY, key의 업무 경로가 expectedRootPath와 다르면 OBJECT_KEY_ROOT_PATH_MISMATCH
   */
  public static ServerObjectKey restore(String expectedRootPath, String key) {
    String expected = StorageObjectRules.validateRootPath(expectedRootPath);
    Matcher matcher = FORMAT.matcher(key == null ? "" : key);
    if (!matcher.matches()
        || !StorageObjectRules.ALLOWED_CONTENT_TYPES.containsValue(matcher.group("extension"))
        || !isNormalizedRootPath(matcher.group("rootPath"))) {
      throw new FileException(INVALID_OBJECT_KEY);
    }
    if (!expected.equals(matcher.group("rootPath"))) {
      throw new FileException(OBJECT_KEY_ROOT_PATH_MISMATCH);
    }
    return new ServerObjectKey(expected, key);
  }

  // 앞뒤 구분자가 있으면 정규화 결과와 달라지므로 key 안의 경로로 인정하지 않는다
  private static boolean isNormalizedRootPath(String rootPath) {
    try {
      return rootPath.equals(StorageObjectRules.validateRootPath(rootPath));
    } catch (FileException e) {
      return false;
    }
  }

  /** 앞뒤 구분자를 지운 업무 경로. {@value #SERVER_PREFIX} 경로는 포함하지 않는다. */
  public String rootPath() {
    return rootPath;
  }

  /** 저장소 객체 key 전체. */
  public String value() {
    return value;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof ServerObjectKey other && value.equals(other.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(value);
  }

  @Override
  public String toString() {
    return value;
  }
}
