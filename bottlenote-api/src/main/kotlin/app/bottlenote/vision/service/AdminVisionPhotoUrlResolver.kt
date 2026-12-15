package app.bottlenote.vision.service

import app.bottlenote.common.file.StorageObjectRules
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

// 사진 조회 URL은 storage의 공개 규칙(StorageObjectRules.viewUrl)으로 만든다. 서버 업로드가 돌려주는 URL과 같은 조합이다.
@Component
class AdminVisionPhotoUrlResolver(
	@Value("\${amazon.aws.cloudFrontUrl}") private val cloudFrontUrl: String
) {
	fun resolve(photoObjectKey: String): String = StorageObjectRules.viewUrl(cloudFrontUrl, photoObjectKey)
}
