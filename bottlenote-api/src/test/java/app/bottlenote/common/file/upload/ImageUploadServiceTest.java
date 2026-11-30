package app.bottlenote.common.file.upload;

import static java.time.format.DateTimeFormatter.ofPattern;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.bottlenote.common.file.dto.request.ImageUploadRequest;
import app.bottlenote.common.file.dto.response.ImageUploadItem;
import app.bottlenote.common.file.dto.response.ImageUploadResponse;
import app.bottlenote.common.file.exception.FileException;
import app.bottlenote.common.file.exception.FileExceptionCode;
import app.bottlenote.common.file.service.ImageUploadService;
import app.bottlenote.common.file.service.ResourceCommandService;
import app.bottlenote.common.file.upload.fixture.InMemoryResourceLogRepository;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Tag("unit")
@DisplayName("[unit] [service] ImageUploadService")
class ImageUploadServiceTest {

  private static final Logger log = LoggerFactory.getLogger(ImageUploadServiceTest.class);
  private static final String BUCKET_NAME = "test-bucket";
  private static final String CLOUD_FRONT_URL = "https://cdn.example.com";
  private static final String UPLOAD_DATE = LocalDate.of(2024, 5, 1).format(ofPattern("yyyyMMdd"));
  private static final String FAKE_UUID = "ddd8d2d8-7b0c-47e9-91d0-d21251f891e8";

  private ImageUploadService imageUploadService;
  private S3Presigner s3Presigner;
  private InMemoryResourceLogRepository resourceLogRepository;
  private AtomicInteger preSignUrlCount;

  @BeforeEach
  void setUp() {
    preSignUrlCount = new AtomicInteger();
    s3Presigner =
        S3Presigner.builder()
            .region(Region.AP_NORTHEAST_2)
            .credentialsProvider(
                StaticCredentialsProvider.create(AwsBasicCredentials.create("access", "secret")))
            .build();
    resourceLogRepository = new InMemoryResourceLogRepository();
    ResourceCommandService resourceCommandService =
        new ResourceCommandService(resourceLogRepository);
    imageUploadService =
        new ImageUploadService(resourceCommandService, s3Presigner, BUCKET_NAME, CLOUD_FRONT_URL) {
          @Override
          public String getImageKey(String rootPath, Long index, String contentType) {
            if (rootPath.startsWith(PATH_DELIMITER)) {
              rootPath = rootPath.substring(1);
            }
            if (rootPath.endsWith(PATH_DELIMITER)) {
              rootPath = rootPath.substring(0, rootPath.length() - 1);
            }
            String extension = ALLOWED_CONTENT_TYPES.get(contentType);
            if (extension == null) {
              throw new FileException(FileExceptionCode.UNSUPPORTED_CONTENT_TYPE);
            }
            String imageId = index + KEY_DELIMITER + FAKE_UUID + "." + extension;
            return rootPath + PATH_DELIMITER + UPLOAD_DATE + PATH_DELIMITER + imageId;
          }

          @Override
          public String generatePreSignUrl(String imageKey, String contentType) {
            preSignUrlCount.incrementAndGet();
            return super.generatePreSignUrl(imageKey, contentType);
          }
        };
  }

  @AfterEach
  void closePresigner() {
    if (s3Presigner != null) {
      s3Presigner.close();
    }
  }

  @Nested
  @DisplayName("PreSigned URL 생성 테스트")
  class PreSignedUrlTest {

    @Test
    @DisplayName("PreSignUrl을 생성할 수 있다")
    void test_1() {
      // given
      String imageKey = imageUploadService.getImageKey("review", 1L, "image/jpeg");

      // when
      String preSignUrl = imageUploadService.generatePreSignUrl(imageKey, "image/jpeg");

      // then
      log.info("PreSignUrl: {}", preSignUrl);
      assertNotNull(preSignUrl);
      assertTrue(preSignUrl.startsWith("https://" + BUCKET_NAME + ".s3."));
      assertTrue(preSignUrl.contains(imageKey));
      assertTrue(preSignUrl.contains("X-Amz-Algorithm="));
    }

    @Test
    @DisplayName("업로드용 인증 URL을 생성할 수 있다")
    void test_2() {
      // given
      ImageUploadRequest request = new ImageUploadRequest("review", 2L, null);

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrl(request);

      // then
      assertNotNull(response);
      assertEquals(request.uploadSize(), response.uploadSize());
      assertEquals(5, response.expiryTime());
      assertEquals(BUCKET_NAME, response.bucketName());

      for (Long index = 1L; index <= response.imageUploadInfo().size(); index++) {
        String imageKey = imageUploadService.getImageKey(request.rootPath(), index, "image/jpeg");
        String viewUrlExpected = imageUploadService.generateViewUrl(CLOUD_FRONT_URL, imageKey);

        ImageUploadItem info = response.imageUploadInfo().get((int) (index - 1));

        log.info("[{}] ImageUploadItem: {}", index, info);
        assertEquals(index, info.order());
        // presigned URL은 서명에 요청 시각이 들어가 재생성한 값과 문자열이 같다는 보장이 없다.
        // 시각에 무관한 구성 요소만 검증한다.
        assertTrue(info.uploadUrl().startsWith("https://" + BUCKET_NAME + ".s3."));
        assertTrue(info.uploadUrl().contains(imageKey));
        assertTrue(info.uploadUrl().contains("X-Amz-Algorithm="));
        assertTrue(
            info.uploadUrl().contains("X-Amz-Expires=" + (int) TimeUnit.MINUTES.toSeconds(5)));
        assertEquals(viewUrlExpected, info.viewUrl());
      }
    }

    @Test
    @DisplayName("단건 이미지 업로드 URL을 생성할 수 있다")
    void test_3() {
      // given
      ImageUploadRequest request = new ImageUploadRequest("review", 1L, null);

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrl(request);

      // then
      assertNotNull(response);
      assertEquals(1, response.uploadSize());
      assertEquals(BUCKET_NAME, response.bucketName());

      ImageUploadItem item = response.imageUploadInfo().get(0);
      assertTrue(item.uploadUrl().startsWith("https://" + BUCKET_NAME + ".s3."));
      assertTrue(item.viewUrl().startsWith(CLOUD_FRONT_URL));
    }
  }

  @Nested
  @DisplayName("View URL 생성 테스트")
  class ViewUrlTest {

    @Test
    @DisplayName("조회용 URL을 생성할 수 있다")
    void test_1() {
      // given
      String imageKey = imageUploadService.getImageKey("review", 1L, "image/jpeg");

      // when
      String viewUrl = imageUploadService.generateViewUrl(CLOUD_FRONT_URL, imageKey);

      // then
      log.info("ViewUrl: {}", viewUrl);
      assertNotNull(viewUrl);
      assertEquals(CLOUD_FRONT_URL + "/" + imageKey, viewUrl);
    }

    @Test
    @DisplayName("CloudFront URL 끝에 slash가 있어도 조회용 URL에 중복 slash가 생기지 않는다")
    void generateViewUrl_whenCloudFrontUrlHasTrailingSlash_normalizesUrl() {
      // given
      String imageKey = imageUploadService.getImageKey("review", 1L, "image/jpeg");

      // when
      String viewUrl = imageUploadService.generateViewUrl(CLOUD_FRONT_URL + "/", imageKey);

      // then
      assertEquals(CLOUD_FRONT_URL + "/" + imageKey, viewUrl);
    }
  }

  @Nested
  @DisplayName("ResourceLog 저장 테스트")
  class ResourceLogTest {

    @Test
    @DisplayName("어드민 PreSign URL 생성은 응답 전 CREATED 로그를 저장한다")
    void getPreSignUrlForAdmin_savesCreatedLogsSynchronously() {
      // given
      Long adminId = 1L;
      ImageUploadRequest request = new ImageUploadRequest("review", 2L, null);

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrlForAdmin(adminId, request);

      // then
      assertEquals(2, response.imageUploadInfo().size());
      assertEquals(2, resourceLogRepository.findByUserId(adminId).size());
      response
          .imageUploadInfo()
          .forEach(
              item ->
                  assertTrue(
                      resourceLogRepository
                          .findByResourceKey(item.viewUrl().substring(CLOUD_FRONT_URL.length() + 1))
                          .isPresent()));
    }
  }

  @Nested
  @DisplayName("업로드 요청 검증 테스트")
  class UploadRequestValidationTest {

    private static final Long ADMIN_ID = 1L;

    private void assertRejected(ImageUploadRequest request, FileExceptionCode expected) {
      FileException exception =
          assertThrows(
              FileException.class,
              () -> imageUploadService.getPreSignUrlForAdmin(ADMIN_ID, request));
      assertEquals(expected, exception.getExceptionCode());
      assertEquals(0, preSignUrlCount.get());
      assertTrue(resourceLogRepository.findAll().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 50L})
    @DisplayName("uploadSize가 1 이상 50 이하일 때 그 개수만큼 URL을 발급한다")
    void getPreSignUrl_whenUploadSizeWithinRange_issuesUrls(long uploadSize) {
      // given
      ImageUploadRequest request = new ImageUploadRequest("review", uploadSize, null);

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrlForAdmin(ADMIN_ID, request);

      // then
      assertEquals(uploadSize, response.imageUploadInfo().size());
      assertEquals(uploadSize, preSignUrlCount.get());
      assertEquals(uploadSize, resourceLogRepository.findByUserId(ADMIN_ID).size());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, 51L, Long.MAX_VALUE})
    @DisplayName("uploadSize가 1 미만이거나 50 초과일 때 URL 발급과 로그 저장 없이 거부한다")
    void getPreSignUrl_whenUploadSizeOutOfRange_rejects(long uploadSize) {
      assertRejected(
          new ImageUploadRequest("review", uploadSize, null),
          FileExceptionCode.INVALID_UPLOAD_SIZE);
    }

    @Test
    @DisplayName("사용자 경로에서 uploadSize가 상한을 넘을 때 URL 발급 없이 거부한다")
    void getPreSignUrl_whenUserRequestExceedsMax_rejects() {
      // given
      ImageUploadRequest request = new ImageUploadRequest("review", 51L, null);

      // when
      FileException exception =
          assertThrows(FileException.class, () -> imageUploadService.getPreSignUrl(request));

      // then
      assertEquals(FileExceptionCode.INVALID_UPLOAD_SIZE, exception.getExceptionCode());
      assertEquals(0, preSignUrlCount.get());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
        strings = {
          " ",
          "/",
          "//review",
          "review//test",
          "../review",
          "review/../admin",
          "review/..",
          "re view",
          "review\n",
          "review\ttest",
          "review.png",
          "review%2F..",
          "리뷰",
          "review?x=1"
        })
    @DisplayName("rootPath가 비었거나 허용하지 않은 문자·세그먼트를 포함할 때 URL 발급과 로그 저장 없이 거부한다")
    void getPreSignUrl_whenRootPathInvalid_rejects(String rootPath) {
      assertRejected(
          new ImageUploadRequest(rootPath, 1L, null), FileExceptionCode.INVALID_ROOT_PATH);
    }

    @Test
    @DisplayName("rootPath가 100자를 넘을 때 URL 발급과 로그 저장 없이 거부한다")
    void getPreSignUrl_whenRootPathTooLong_rejects() {
      assertRejected(
          new ImageUploadRequest("a".repeat(101), 1L, null), FileExceptionCode.INVALID_ROOT_PATH);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {"review", "/review/", "admin/test", "admin/upload-test", "user_profile/2024"})
    @DisplayName("rootPath가 영문·숫자·_·- 세그먼트로 이루어질 때 URL을 발급하고 앞뒤 /를 제거한 키를 만든다")
    void getPreSignUrl_whenRootPathValid_issuesUrl(String rootPath) {
      // given
      ImageUploadRequest request = new ImageUploadRequest(rootPath, 1L, null);
      String expectedPrefix = rootPath.replaceAll("^/|/$", "") + "/" + UPLOAD_DATE + "/";

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrlForAdmin(ADMIN_ID, request);

      // then
      assertEquals(1, response.imageUploadInfo().size());
      String viewUrl = response.imageUploadInfo().get(0).viewUrl();
      assertTrue(viewUrl.startsWith(CLOUD_FRONT_URL + "/" + expectedPrefix));
    }

    @Test
    @DisplayName("rootPath가 정확히 100자일 때 URL을 발급한다")
    void getPreSignUrl_whenRootPathAtMaxLength_issuesUrl() {
      // given
      ImageUploadRequest request = new ImageUploadRequest("a".repeat(100), 1L, null);

      // when
      ImageUploadResponse response = imageUploadService.getPreSignUrlForAdmin(ADMIN_ID, request);

      // then
      assertEquals(1, response.imageUploadInfo().size());
    }
  }

  @Nested
  @DisplayName("이미지 키 생성 테스트")
  class ImageKeyTest {

    @Test
    @DisplayName("이미지 루트 경로와 인덱스를 제공해 이미지 키를 생성할 수 있다")
    void test_1() {
      // given & when
      String imageKey = imageUploadService.getImageKey("review", 1L, "image/jpeg");
      String expected = "review/" + UPLOAD_DATE + "/1-" + FAKE_UUID + ".jpg";

      // then
      log.info("ImageKey: {}", imageKey);
      assertNotNull(imageKey);
      assertEquals(expected, imageKey);
    }

    @Test
    @DisplayName("video/mp4 contentType으로 키 생성 시 확장자가 .mp4이다")
    void test_2() {
      // given & when
      String imageKey = imageUploadService.getImageKey("review", 1L, "video/mp4");

      // then
      log.info("ImageKey: {}", imageKey);
      assertTrue(imageKey.endsWith(".mp4"));
    }

    @Test
    @DisplayName("허용된 모든 contentType으로 키를 생성할 수 있다")
    void test_3() {
      // given
      Map<String, String> expectedExtensions =
          Map.of(
              "image/jpeg",
              ".jpg",
              "image/png",
              ".png",
              "image/webp",
              ".webp",
              "video/mp4",
              ".mp4");

      expectedExtensions.forEach(
          (contentType, extension) -> {
            // when
            String imageKey = imageUploadService.getImageKey("review", 1L, contentType);

            // then
            log.info("contentType: {} -> ImageKey: {}", contentType, imageKey);
            assertTrue(
                imageKey.endsWith(extension),
                "contentType " + contentType + "의 확장자는 " + extension + "이어야 한다");
          });
    }

    @Test
    @DisplayName("허용되지 않은 contentType으로 키 생성 시 예외가 발생한다")
    void test_4() {
      // given & when & then
      assertThrows(
          FileException.class,
          () -> imageUploadService.getImageKey("review", 1L, "application/zip"));
    }
  }

  @Nested
  @DisplayName("만료 시간 테스트")
  class ExpiryTimeTest {

    @Test
    @DisplayName("기본 만료 시간은 5분이다")
    void test_1() {
      // given
      Calendar expectedExpiryTime = Calendar.getInstance();
      expectedExpiryTime.add(Calendar.MINUTE, 5);

      // when
      Calendar actualExpiryTime = imageUploadService.getUploadExpiryTime(null);

      // then
      log.info("ExpiryTime: {}", actualExpiryTime);
      long diffInMillis =
          Math.abs(expectedExpiryTime.getTimeInMillis() - actualExpiryTime.getTimeInMillis());
      assertTrue(
          diffInMillis < TimeUnit.SECONDS.toMillis(1),
          "The difference should be less than 1 second");
    }

    @Test
    @DisplayName("최대 만료 시간은 10분이다")
    void test_2() {
      // given
      Calendar expectedExpiryTime = Calendar.getInstance();
      expectedExpiryTime.add(Calendar.MINUTE, 10);

      // when
      Calendar actualExpiryTime = imageUploadService.getUploadExpiryTime(10);

      // then
      long diffInMillis =
          Math.abs(expectedExpiryTime.getTimeInMillis() - actualExpiryTime.getTimeInMillis());
      assertTrue(
          diffInMillis < TimeUnit.SECONDS.toMillis(1),
          "The difference should be less than 1 second");
      assertThrows(FileException.class, () -> imageUploadService.getUploadExpiryTime(11));
    }
  }
}
