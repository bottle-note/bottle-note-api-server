package app.bottlenote.common.file.controller.docs;

import app.bottlenote.common.file.dto.response.ImageUploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 이미지 업로드 엔드포인트의 문서 설명. */
public final class ImageUploadApiDocs {

  private ImageUploadApiDocs() {}

  @Target(ElementType.TYPE)
  @Retention(RetentionPolicy.RUNTIME)
  @Tag(name = "공통")
  public @interface ApiTag {}

  @Target(ElementType.METHOD)
  @Retention(RetentionPolicy.RUNTIME)
  @Operation(
      summary = "이미지 업로드용 임시 주소를 발급한다",
      description =
          """
          이미지를 저장소에 직접 올릴 수 있는 임시 주소를 발급합니다.

          서버를 거치지 않고 클라이언트가 이 주소로 파일을 올린 뒤, 함께 받은 조회 주소를 리뷰나 프로필 등록 요청에 넣습니다.
          임시 주소는 일정 시간이 지나면 만료됩니다. 한 번에 여러 장이 필요하면 개수를 지정해 요청합니다.

          uploadSize는 1 이상 50 이하이며 지정하지 않으면 1입니다.
          rootPath는 필수이며 전체 100자 이하입니다.
          앞뒤의 / 한 개씩은 허용하며, 그 사이는 영문·숫자·_·-로 된 경로 조각을 /로 이어야 합니다(예: review).
          """,
      responses = {
        @ApiResponse(
            responseCode = "200",
            description = "업로드 주소와 조회 주소",
            content = @Content(schema = @Schema(implementation = ImageUploadResponse.class))),
        @ApiResponse(
            responseCode = "400",
            description =
                "uploadSize 범위(INVALID_UPLOAD_SIZE), rootPath 형식(INVALID_ROOT_PATH) 또는"
                    + " contentType(UNSUPPORTED_CONTENT_TYPE)이 올바르지 않습니다.",
            content = @Content(schema = @Schema(ref = "#/components/schemas/ErrorResponse")))
      })
  public @interface GetPreSignUrl {}
}
