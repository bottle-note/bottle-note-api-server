package app.bottlenote.common.file.dto.response;

/**
 * 서버 업로드 결과.
 *
 * @param key 저장소 객체 key
 * @param viewUrl CloudFront 기반 조회 URL
 */
public record ServerUploadItem(String key, String viewUrl) {}
