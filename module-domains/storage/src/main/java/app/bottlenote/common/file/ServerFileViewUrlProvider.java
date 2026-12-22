package app.bottlenote.common.file;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
public class ServerFileViewUrlProvider {
  private final S3Presigner presigner;
  private final String bucket;

  public ServerFileViewUrlProvider(
      S3Presigner presigner, @Value("${amazon.aws.bucket}") String bucket) {
    this.presigner = presigner;
    this.bucket = bucket;
  }

  public String issue(ServerObjectKey key) {
    return presigner
        .presignGetObject(
            request ->
                request
                    .signatureDuration(Duration.ofMinutes(5))
                    .getObjectRequest(
                        get ->
                            get.bucket(bucket)
                                .key(key.value())
                                .responseCacheControl("private, no-store")))
        .url()
        .toString();
  }
}
