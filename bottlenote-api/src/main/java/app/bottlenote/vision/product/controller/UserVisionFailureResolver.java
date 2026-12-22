package app.bottlenote.vision.product.controller;

import app.bottlenote.vision.exception.VisionException;
import app.bottlenote.vision.exception.VisionExceptionCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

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
    if (!upload && !("GET".equals(request.getMethod()) && path.equals("/api/v1/vision/quota")))
      return null;
    VisionExceptionCode code =
        switch (ex) {
          case VisionException failure -> (VisionExceptionCode) failure.getExceptionCode();
          case MaxUploadSizeExceededException size -> VisionExceptionCode.PHOTO_TOO_LARGE;
          case MultipartException multipart -> VisionExceptionCode.PHOTO_REQUIRED;
          case MissingServletRequestPartException missing -> VisionExceptionCode.PHOTO_REQUIRED;
          case HttpMediaTypeNotSupportedException type -> VisionExceptionCode.PHOTO_REQUIRED;
          default -> null;
        };
    if (code == null) return null;
    var entity =
        UserVisionErrors.response(
            code,
            !upload || code == VisionExceptionCode.ANALYSIS_QUOTA_UNAVAILABLE
                ? null
                : Boolean.FALSE);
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
