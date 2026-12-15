package app.bottlenote.vision.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** 사진 지문과 프롬프트 버전에 쓰는 SHA-256 16진수 문자열. */
public final class Sha256 {

  private Sha256() {}

  public static String hex(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      // 모든 JVM 구현은 SHA-256을 제공해야 하므로 없으면 실행 환경 오류다
      throw new IllegalStateException("SHA-256을 사용할 수 없습니다", e);
    }
  }
}
