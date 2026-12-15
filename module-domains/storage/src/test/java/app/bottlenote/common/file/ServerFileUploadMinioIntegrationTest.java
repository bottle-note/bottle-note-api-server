package app.bottlenote.common.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.bottlenote.common.file.dto.request.ServerUploadRequest;
import app.bottlenote.common.file.dto.response.ServerUploadItem;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.common.file.service.ImageUploadService;
import app.bottlenote.common.file.service.S3ServerFileDeleter;
import app.bottlenote.common.file.service.S3ServerFileUploader;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MinIOContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Tag("integration")
@Testcontainers
@DisplayName("[integration] 서버 업로드 MinIO 기반 테스트")
class ServerFileUploadMinioIntegrationTest {
  private static final String MINIO_ACCESS_KEY = "minioadmin";
  private static final String MINIO_SECRET_KEY = "minioadmin";
  private static final String TEST_BUCKET = "test-bucket";
  private static final String CLOUD_FRONT_URL = "https://cdn.example.com/";
  private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x10, 0x20};

  @Container
  static MinIOContainer minioContainer =
      new MinIOContainer(
              DockerImageName.parse(
                      "cgr.dev/chainguard/minio@sha256:6a1d0b45c8669726bba580ced0bfa4cb9fdeed1ed636dfabd81d1577beb6937b")
                  .asCompatibleSubstituteFor("minio/minio"))
          .withUserName(MINIO_ACCESS_KEY)
          .withPassword(MINIO_SECRET_KEY);

  // presigned 발급의 key 생성만 쓰므로 저장소 의존은 넣지 않는다
  private static final PreSignUrlProvider PRESIGNED =
      new ImageUploadService(null, null, TEST_BUCKET, CLOUD_FRONT_URL);

  private static S3Client s3Client;
  private ServerFileUploader uploader;
  private ServerFileDeleter deleter;

  @BeforeAll
  static void setUpContainer() {
    s3Client =
        S3Client.builder()
            .endpointOverride(URI.create(minioContainer.getS3URL()))
            .region(Region.US_EAST_1)
            .credentialsProvider(
                StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(MINIO_ACCESS_KEY, MINIO_SECRET_KEY)))
            .serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())
            .build();
    s3Client.createBucket(CreateBucketRequest.builder().bucket(TEST_BUCKET).build());
  }

  @AfterAll
  static void closeClient() {
    if (s3Client != null) {
      s3Client.close();
    }
  }

  @BeforeEach
  void setUp() {
    uploader = new S3ServerFileUploader(s3Client, TEST_BUCKET, CLOUD_FRONT_URL);
    deleter = new S3ServerFileDeleter(s3Client, TEST_BUCKET);
  }

  private ServerUploadItem upload(String rootPath) {
    return uploader.upload(new ServerUploadRequest(JPEG, "image/jpeg", rootPath));
  }

  // presigned URL로 올라온 객체를 흉내 내려고 key를 지정해 직접 넣는다
  private static void putObject(String key) {
    s3Client.putObject(
        PutObjectRequest.builder().bucket(TEST_BUCKET).key(key).contentType("image/jpeg").build(),
        RequestBody.fromBytes(JPEG));
  }

  private static boolean exists(String key) {
    try {
      s3Client.headObject(HeadObjectRequest.builder().bucket(TEST_BUCKET).key(key).build());
      return true;
    } catch (NoSuchKeyException e) {
      return false;
    }
  }

  @Nested
  @DisplayName("삭제")
  class DeleteCase {

    @Test
    @DisplayName("서버가 올린 객체를 같은 업무 경로로 되살린 key로 지우면 저장소에서 사라진다")
    void 서버가_올린_객체를_지울_수_있다() {
      String key = upload("vision").key().value();

      deleter.delete(ServerObjectKey.restore("vision", key));

      assertThat(exists(key)).isFalse();
    }

    @Test
    @DisplayName("이미 없는 객체를 지워도 성공으로 본다")
    void 없는_객체를_지워도_성공한다() {
      ServerObjectKey key = upload("vision").key();
      deleter.delete(key);

      deleter.delete(key);
    }

    @Test
    @DisplayName("구형 presigned 형식의 객체는 INVALID_OBJECT_KEY로 거부하고 원본을 남긴다")
    void 구형_presigned_객체를_지우지_않는다() {
      String key = "1-vision/20240601/" + UUID.randomUUID() + ".jpg";
      putObject(key);

      assertDeleteRejected("vision", key, FileExceptionCode.INVALID_OBJECT_KEY);
      assertThat(exists(key)).isTrue();
    }

    @Test
    @DisplayName("현행 presigned 형식의 객체는 INVALID_OBJECT_KEY로 거부하고 원본을 남긴다")
    void 현행_presigned_객체를_지우지_않는다() {
      String key = PRESIGNED.getImageKey("server/vision", 1L, "image/jpeg");
      putObject(key);

      assertDeleteRejected("server/vision", key, FileExceptionCode.INVALID_OBJECT_KEY);
      assertDeleteRejected("vision", key, FileExceptionCode.INVALID_OBJECT_KEY);
      assertThat(exists(key)).isTrue();
    }

    @Test
    @DisplayName("다른 업무 경로로 서버가 올린 객체는 OBJECT_KEY_ROOT_PATH_MISMATCH로 거부하고 원본을 남긴다")
    void 다른_업무_경로의_객체를_지우지_않는다() {
      String key = upload("review").key().value();

      assertDeleteRejected("vision", key, FileExceptionCode.OBJECT_KEY_ROOT_PATH_MISMATCH);
      assertThat(exists(key)).isTrue();
    }

    @Test
    @DisplayName("형식이 깨진 key의 객체는 INVALID_OBJECT_KEY로 거부하고 원본을 남긴다")
    void 형식이_깨진_객체를_지우지_않는다() {
      String key = "server/vision/20261215/profile.jpg";
      putObject(key);

      assertDeleteRejected("vision", key, FileExceptionCode.INVALID_OBJECT_KEY);
      assertThat(exists(key)).isTrue();
    }

    @Test
    @DisplayName("버킷이 없어 저장소가 거부하면 SDK 예외를 원인으로 담은 DELETE_FAILED 예외를 던진다")
    void 저장소_오류를_삭제_실패로_변환한다() {
      ServerObjectKey key = upload("vision").key();
      ServerFileDeleter missingBucket = new S3ServerFileDeleter(s3Client, "missing-bucket");

      assertThatThrownBy(() -> missingBucket.delete(key))
          .isInstanceOfSatisfying(
              FileException.class,
              e -> {
                assertThat(e.getExceptionCode()).isEqualTo(FileExceptionCode.DELETE_FAILED);
                assertThat(e.getCause()).isInstanceOf(SdkException.class);
              });
    }

    private void assertDeleteRejected(String rootPath, String key, FileExceptionCode code) {
      assertThatThrownBy(() -> deleter.delete(ServerObjectKey.restore(rootPath, key)))
          .isInstanceOfSatisfying(
              FileException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
    }
  }

  @Nested
  @DisplayName("업로드 성공")
  class SuccessCase {

    @Test
    @DisplayName("서버가 가진 바이트를 올리면 같은 내용과 Content-Type으로 저장하고 key와 조회 URL을 돌려준다")
    void 서버_바이트를_업로드할_수_있다() {
      ServerUploadItem item =
          uploader.upload(new ServerUploadRequest(JPEG, "image/jpeg", "/vision/analysis/"));

      String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
      assertThat(item.key().value())
          .startsWith("server/vision/analysis/" + today + "/")
          .endsWith(".jpg");
      assertThat(item.key().rootPath()).isEqualTo("vision/analysis");
      assertThat(item.viewUrl()).isEqualTo("https://cdn.example.com/" + item.key().value());

      ResponseBytes<GetObjectResponse> stored =
          s3Client.getObjectAsBytes(
              GetObjectRequest.builder().bucket(TEST_BUCKET).key(item.key().value()).build());
      assertThat(stored.asByteArray()).isEqualTo(JPEG);
      assertThat(stored.response().contentType()).isEqualTo("image/jpeg");
    }

    @Test
    @DisplayName("같은 경로로 두 번 올려도 서로 다른 key로 저장한다")
    void 같은_경로에_여러_번_업로드할_수_있다() {
      ServerUploadRequest request = new ServerUploadRequest(JPEG, "image/jpeg", "vision");

      assertThat(uploader.upload(request).key()).isNotEqualTo(uploader.upload(request).key());
    }
  }

  @Nested
  @DisplayName("업로드 거부")
  class FailureCase {

    @Test
    @DisplayName("허용하지 않는 Content-Type이면 UNSUPPORTED_CONTENT_TYPE 예외를 던진다")
    void 허용하지_않는_Content_Type을_거부한다() {
      assertCode(
          new ServerUploadRequest(JPEG, "image/heic", "vision"),
          FileExceptionCode.UNSUPPORTED_CONTENT_TYPE);
    }

    @Test
    @DisplayName("경로에 허용하지 않는 문자가 있으면 INVALID_ROOT_PATH 예외를 던진다")
    void 잘못된_경로를_거부한다() {
      assertCode(
          new ServerUploadRequest(JPEG, "image/jpeg", "../vision"),
          FileExceptionCode.INVALID_ROOT_PATH);
    }

    @Test
    @DisplayName("내용이 비어 있으면 EMPTY_UPLOAD_CONTENT 예외를 던진다")
    void 빈_내용을_거부한다() {
      assertCode(
          new ServerUploadRequest(new byte[0], "image/jpeg", "vision"),
          FileExceptionCode.EMPTY_UPLOAD_CONTENT);
    }

    @Test
    @DisplayName("버킷이 없어 저장소가 거부하면 SDK 예외를 원인으로 담은 UPLOAD_FAILED 예외를 던진다")
    void 저장소_오류를_업로드_실패로_변환한다() {
      ServerFileUploader missingBucket =
          new S3ServerFileUploader(s3Client, "missing-bucket", CLOUD_FRONT_URL);

      assertThatThrownBy(
              () -> missingBucket.upload(new ServerUploadRequest(JPEG, "image/jpeg", "vision")))
          .isInstanceOfSatisfying(
              FileException.class,
              e -> {
                assertThat(e.getExceptionCode()).isEqualTo(FileExceptionCode.UPLOAD_FAILED);
                assertThat(e.getCause()).isInstanceOf(SdkException.class);
              });
    }

    private void assertCode(ServerUploadRequest request, FileExceptionCode code) {
      assertThatThrownBy(() -> uploader.upload(request))
          .isInstanceOfSatisfying(
              FileException.class, e -> assertThat(e.getExceptionCode()).isEqualTo(code));
    }
  }
}
