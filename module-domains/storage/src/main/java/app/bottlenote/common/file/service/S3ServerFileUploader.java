package app.bottlenote.common.file.service;

import static app.bottlenote.common.file.exception.FileExceptionCode.UPLOAD_FAILED;

import app.bottlenote.common.annotation.ThirdPartyService;
import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.ServerObjectKey;
import app.bottlenote.common.file.ServerUploadPolicy;
import app.bottlenote.common.file.ServerUploadPolicy.ValidatedUpload;
import app.bottlenote.common.file.StorageObjectRules;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;
import app.bottlenote.common.file.exception.FileException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Slf4j
@ThirdPartyService
public class S3ServerFileUploader implements ServerFileUploader {
  private final S3Client s3Client;
  private final String bucketName;
  private final String cloudFrontUrl;

  public S3ServerFileUploader(
      S3Client s3Client,
      @Value("${amazon.aws.bucket}") String bucketName,
      @Value("${amazon.aws.cloudFrontUrl}") String cloudFrontUrl) {
    this.s3Client = s3Client;
    this.bucketName = bucketName;
    this.cloudFrontUrl = cloudFrontUrl;
  }

  @Override
  public ServerUploadItem upload(ServerUploadRequest request) {
    ValidatedUpload upload = ServerUploadPolicy.validate(request);
    ServerObjectKey key = upload.newKey();

    try {
      s3Client.putObject(
          PutObjectRequest.builder()
              .bucket(bucketName)
              .key(key.value())
              .contentType(upload.contentType())
              .contentLength((long) request.size())
              .build(),
          RequestBody.fromBytes(request.content()));
    } catch (SdkException e) {
      log.warn(
          "[ServerUpload] S3 업로드 실패 rootPath={}, failure={}", key.rootPath(), S3FailureType.of(e));
      throw new FileException(UPLOAD_FAILED, e);
    }
    return new ServerUploadItem(key, StorageObjectRules.viewUrl(cloudFrontUrl, key.value()));
  }
}
