package app.bottlenote.common.file.dto.response;

import app.bottlenote.common.file.ServerObjectKey;

/**
 * 서버 업로드 결과.
 *
 * @param key 저장소 객체 key. 보관할 때는 {@link ServerObjectKey#value()}를 쓴다
 * @param viewUrl CloudFront 기반 조회 URL
 */
public record ServerUploadItem(ServerObjectKey key, String viewUrl) {}
