package app.bottlenote.vision.product.controller;

import app.bottlenote.global.annotation.SecurityPolicy;
import app.bottlenote.global.data.response.GlobalResponse;
import app.bottlenote.global.security.SecurityContextUtil;
import app.bottlenote.user.exception.UserException;
import app.bottlenote.user.exception.UserExceptionCode;
import app.bottlenote.vision.domain.VisionAnalysisResult;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import app.bottlenote.vision.product.controller.docs.UserVisionApiDocs;
import app.bottlenote.vision.product.dto.request.UserVisionRegistrationRequest;
import app.bottlenote.vision.product.dto.response.UserVisionAnalysisResponse;
import app.bottlenote.vision.product.dto.response.UserVisionRegistrationResponse;
import app.bottlenote.vision.product.dto.response.VisionQuotaResponse;
import app.bottlenote.vision.product.service.UserVisionResultService;
import app.bottlenote.vision.service.UserVisionService;
import app.bottlenote.vision.service.VisionRegistrationService;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

@RestController
@RequestMapping("/api/v1/vision")
@RequiredArgsConstructor
@SecurityPolicy
@UserVisionApiDocs.ApiTag
public class UserVisionController {
  private final UserVisionService service;
  private final UserVisionResultService results;
  private final VisionRegistrationService registrations;

  @GetMapping("/analyses/{analysisId}")
  @UserVisionApiDocs.Detail
  public ResponseEntity<GlobalResponse> getVisionAnalysis(
      @Parameter(description = "본인 분석 기록 ID", example = "123") @PathVariable long analysisId) {
    var result = results.getDetail(userId(), analysisId);
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
        .body(GlobalResponse.ok(result).getBody());
  }

  @PostMapping("/registration-requests")
  @UserVisionApiDocs.Register
  public ResponseEntity<GlobalResponse> createVisionRegistration(
      @Valid @RequestBody UserVisionRegistrationRequest request) {
    long registrationId = registrations.requestForUser(userId(), request.analysisId());
    return GlobalResponse.ok(
        new UserVisionRegistrationResponse(registrationId, request.analysisId()));
  }

  @GetMapping("/quota")
  @UserVisionApiDocs.Quota
  public ResponseEntity<GlobalResponse> getVisionQuota() {
    return GlobalResponse.ok(VisionQuotaResponse.from(service.quota(userId())));
  }

  @PostMapping(value = "/analyses", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @UserVisionApiDocs.Analyze
  public ResponseEntity<GlobalResponse> createVisionAnalysis(
      @RequestPart("photo") MultipartFile photo,
      @Parameter(hidden = true) MultipartHttpServletRequest request)
      throws IOException {
    long userId = userId();
    if (request.getMultiFileMap().values().stream().mapToInt(List::size).sum() != 1) {
      throw new VisionException(VisionExceptionCode.PHOTO_SINGLE_REQUIRED);
    }
    if (photo.isEmpty()) throw new VisionException(VisionExceptionCode.PHOTO_REQUIRED);
    var analysis = service.analyze(userId, photo.getBytes());
    if (analysis.result() instanceof VisionAnalysisResult.Failed failed) {
      return UserVisionErrors.response(
          VisionExceptionCode.from(failed.reason()), analysis.charged());
    }
    return GlobalResponse.ok(UserVisionAnalysisResponse.from(analysis.result(), analysis.quota()));
  }

  private long userId() {
    return SecurityContextUtil.getUserIdByContext()
        .orElseThrow(() -> new UserException(UserExceptionCode.REQUIRED_USER_ID));
  }
}
