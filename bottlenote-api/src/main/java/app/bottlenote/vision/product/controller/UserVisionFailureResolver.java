package app.bottlenote.vision.product.controller;

import static app.bottlenote.global.exception.custom.code.ValidExceptionCode.UNKNOWN_ERROR;

import app.bottlenote.global.data.response.Error;
import app.bottlenote.global.data.response.GlobalResponse;
import app.bottlenote.global.exception.custom.AbstractCustomException;
import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

@Slf4j
@Component
@RequiredArgsConstructor
public class UserVisionFailureResolver implements HandlerExceptionResolver, Ordered {
  private final MappingJackson2HttpMessageConverter jsonConverter;

  @Override
  public ModelAndView resolveException(
      HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
    // multipart 파싱은 컨트롤러 선택 전에 실패할 수 있다.
    String path = request.getRequestURI().substring(request.getContextPath().length());
    boolean upload = "POST".equals(request.getMethod()) && path.equals("/api/v1/vision/analyses");
    boolean product =
        handler instanceof HandlerMethod method
            && method.getBeanType() == UserVisionController.class;
    if (!upload && !product) return null;
    VisionExceptionCode code =
        switch (ex) {
          case VisionException failure -> (VisionExceptionCode) failure.getExceptionCode();
          case MethodArgumentNotValidException invalid -> VisionExceptionCode.ANALYSIS_ID_INVALID;
          case MethodArgumentTypeMismatchException invalid ->
              VisionExceptionCode.ANALYSIS_ID_INVALID;
          case HttpMessageNotReadableException invalid -> VisionExceptionCode.ANALYSIS_ID_INVALID;
          case MaxUploadSizeExceededException size -> VisionExceptionCode.PHOTO_TOO_LARGE;
          case MultipartException multipart -> VisionExceptionCode.PHOTO_REQUIRED;
          case MissingServletRequestPartException missing -> VisionExceptionCode.PHOTO_REQUIRED;
          case HttpMediaTypeNotSupportedException type ->
              upload ? VisionExceptionCode.PHOTO_REQUIRED : null;
          default -> null;
        };
    ResponseEntity<GlobalResponse> entity;
    if (code != null) {
      entity =
          UserVisionErrors.response(
              code,
              !upload || code == VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE
                  ? null
                  : Boolean.FALSE);
    } else if (product
        && !(ex instanceof AbstractCustomException)
        && !(ex instanceof ErrorResponse)) {
      // 예기치 않은 실패에는 내부 예외 원문과 확인하지 못한 차감 여부를 싣지 않는다.
      log.error("[Vision] 사용자 요청 처리 실패 cause={}", ex.getClass().getName());
      entity =
          GlobalResponse.error(
              new Error(UNKNOWN_ERROR, UNKNOWN_ERROR.getHttpStatus(), "서버 내부 오류가 발생했습니다."));
    } else {
      return null;
    }
    var output = new ServletServerHttpResponse(response);
    output.setStatusCode(entity.getStatusCode());
    try {
      jsonConverter.write(entity.getBody(), MediaType.APPLICATION_JSON, output);
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
    return new ModelAndView();
  }

  @Override
  public int getOrder() {
    return HIGHEST_PRECEDENCE + 1;
  }
}
