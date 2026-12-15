package app.bottlenote.common.file.service;

import static app.bottlenote.common.file.exception.FileExceptionCode.EMPTY_UPLOAD_CONTENT;
import static app.bottlenote.common.file.exception.FileExceptionCode.INVALID_ROOT_PATH;
import static app.bottlenote.common.file.exception.FileExceptionCode.UNSUPPORTED_CONTENT_TYPE;
import static app.bottlenote.common.file.exception.FileExceptionCode.UPLOAD_FAILED;

import app.bottlenote.common.annotation.ThirdPartyService;
import app.bottlenote.common.file.PreSignUrlProvider;
import app.bottlenote.common.file.ServerFileUploader;
import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;
import app.bottlenote.common.file.exception.FileException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Slf4j
@ThirdPartyService
public class S3ServerFileUploader implements ServerFileUploader {
  private static final String DELIMITER = PreSignUrlProvider.PATH_DELIMITER;
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

  private final S3Client s3Client;
  private final String bucketName;
  private final String cloudFrontUrl;

  public S3ServerFileUploader(
      S3Client s3Client,
      @Value("${amazon.aws.bucket}") String bucketName,
      @Value("${amazon.aws.cloudFrontUrl}") String cloudFrontUrl) {
    this.s3Client = s3Client;
    this.bucketName = bucketName;
    this.cloudFrontUrl = stripTrailing(cloudFrontUrl);
  }

  @Override
  public ServerUploadItem upload(ServerUploadRequest request) {
    if (request == null || request.size() == 0) {
      throw new FileException(EMPTY_UPLOAD_CONTENT);
    }
    String contentType = normalizeContentType(request.contentType());
    String key = key(normalizeRootPath(request.rootPath()), contentType);

    try {
      s3Client.putObject(
          PutObjectRequest.builder()
              .bucket(bucketName)
              .key(key)
              .contentType(contentType)
              .contentLength((long) request.size())
              .build(),
          RequestBody.fromBytes(request.content()));
    } catch (SdkException e) {
      log.warn(
          "[ServerUpload] S3 업로드 실패 bucket={}, key={}, message={}",
          bucketName,
          key,
          e.getMessage());
      throw new FileException(UPLOAD_FAILED);
    }
    return new ServerUploadItem(key, cloudFrontUrl + DELIMITER + key);
  }

  private String key(String rootPath, String contentType) {
    String extension = PreSignUrlProvider.ALLOWED_CONTENT_TYPES.get(contentType);
    return rootPath
        + DELIMITER
        + LocalDate.now().format(DATE)
        + DELIMITER
        + UUID.randomUUID()
        + "."
        + extension;
  }

  private String normalizeContentType(String contentType) {
    if (contentType == null) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    String normalized = contentType.strip().toLowerCase(Locale.ROOT);
    int semicolon = normalized.indexOf(';');
    if (semicolon > 0) {
      normalized = normalized.substring(0, semicolon).strip();
    }
    if (!PreSignUrlProvider.ALLOWED_CONTENT_TYPES.containsKey(normalized)) {
      throw new FileException(UNSUPPORTED_CONTENT_TYPE);
    }
    return normalized;
  }

  // presigned URL 발급과 같은 경로 규칙을 적용한다
  private String normalizeRootPath(String rootPath) {
    if (rootPath == null
        || rootPath.isBlank()
        || rootPath.length() > PreSignUrlProvider.MAX_ROOT_PATH_LENGTH) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    String stripped = rootPath;
    if (stripped.startsWith(DELIMITER)) {
      stripped = stripped.substring(1);
    }
    if (stripped.endsWith(DELIMITER)) {
      stripped = stripped.substring(0, stripped.length() - 1);
    }
    if (!PreSignUrlProvider.ROOT_PATH_PATTERN.matcher(stripped).matches()) {
      throw new FileException(INVALID_ROOT_PATH);
    }
    return stripped;
  }

  private static String stripTrailing(String url) {
    String normalized = url;
    while (normalized.endsWith(DELIMITER)) {
      normalized = normalized.substring(0, normalized.length() - 1);
    }
    return normalized;
  }
}
