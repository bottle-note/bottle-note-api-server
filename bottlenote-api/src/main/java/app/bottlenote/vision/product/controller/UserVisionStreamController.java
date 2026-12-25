package app.bottlenote.vision.product.controller;

import app.bottlenote.global.annotation.SecurityPolicy;
import app.bottlenote.global.security.SecurityContextUtil;
import app.bottlenote.user.exception.UserException;
import app.bottlenote.user.exception.UserExceptionCode;
import app.bottlenote.vision.product.controller.docs.UserVisionApiDocs;
import app.bottlenote.vision.product.controller.docs.UserVisionStreamDocs;
import io.swagger.v3.oas.annotations.Parameter;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/vision")
@RequiredArgsConstructor
@SecurityPolicy
@UserVisionApiDocs.ApiTag
public class UserVisionStreamController {
  private final UserVisionStream streams;

  @PostMapping(
      value = "/analyses/stream",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
      produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  @UserVisionStreamDocs.Analyze
  public ResponseEntity<SseEmitter> createVisionAnalysisStream(
      @RequestPart("photo") MultipartFile photo,
      @Parameter(hidden = true) MultipartHttpServletRequest request)
      throws IOException {
    long userId =
        SecurityContextUtil.getUserIdByContext()
            .orElseThrow(() -> new UserException(UserExceptionCode.REQUIRED_USER_ID));
    var emitter = streams.open(userId, UserVisionUpload.readPhoto(photo, request));
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_EVENT_STREAM)
        .header(HttpHeaders.CACHE_CONTROL, "private, no-store, no-transform")
        .body(emitter);
  }
}
