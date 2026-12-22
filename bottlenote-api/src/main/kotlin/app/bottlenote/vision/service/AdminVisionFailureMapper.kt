package app.bottlenote.vision.service

import app.bottlenote.vision.constant.VisionFailureReason
import app.bottlenote.vision.exception.VisionException
import app.bottlenote.vision.exception.VisionExceptionCode

object AdminVisionFailureMapper {
	fun toException(reason: VisionFailureReason): VisionException = VisionException(codeOf(reason))

	fun codeOf(reason: VisionFailureReason): VisionExceptionCode = VisionExceptionCode.from(reason)
}
