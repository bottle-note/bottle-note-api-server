package app.bottlenote.vision.service

import app.bottlenote.common.file.PreSignUrlProvider
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

// 사진 조회 URL은 storage의 공개 계약(PreSignUrlProvider.generateViewUrl)으로 만든다.
@Component
class AdminVisionPhotoUrlResolver(
	private val preSignUrlProvider: PreSignUrlProvider,
	@Value("\${amazon.aws.cloudFrontUrl}") private val cloudFrontUrl: String
) {
	fun resolve(photoObjectKey: String): String = preSignUrlProvider.generateViewUrl(cloudFrontUrl, photoObjectKey)
}
