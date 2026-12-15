package app.bottlenote.common.file.service;

import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkException;

/** 로그에 key나 SDK 메시지 원문 대신 남길 S3 실패 유형. */
final class S3FailureType {

  private S3FailureType() {}

  /** 서비스 오류는 오류 코드와 HTTP 상태를, 클라이언트 오류는 예외 클래스 이름을 돌려준다. */
  static String of(SdkException e) {
    if (e instanceof AwsServiceException service && service.awsErrorDetails() != null) {
      return service.awsErrorDetails().errorCode() + "(" + service.statusCode() + ")";
    }
    return e.getClass().getSimpleName();
  }
}
