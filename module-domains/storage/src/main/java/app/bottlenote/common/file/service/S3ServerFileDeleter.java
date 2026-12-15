package app.bottlenote.common.file.service;

import static app.bottlenote.common.file.exception.FileExceptionCode.DELETE_FAILED;

import app.bottlenote.common.annotation.ThirdPartyService;
import app.bottlenote.common.file.ServerFileDeleter;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.exception.FileException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;

@Slf4j
@ThirdPartyService
public class S3ServerFileDeleter implements ServerFileDeleter {
  private final S3Client s3Client;
  private final String bucketName;

  public S3ServerFileDeleter(S3Client s3Client, @Value("${amazon.aws.bucket}") String bucketName) {
    this.s3Client = s3Client;
    this.bucketName = bucketName;
  }

  @Override
  public void delete(ServerObjectKey key) {
    try {
      s3Client.deleteObject(
          DeleteObjectRequest.builder().bucket(bucketName).key(key.value()).build());
    } catch (SdkException e) {
      log.warn(
          "[ServerDelete] S3 삭제 실패 rootPath={}, failure={}", key.rootPath(), S3FailureType.of(e));
      throw new FileException(DELETE_FAILED, e);
    }
  }
}
