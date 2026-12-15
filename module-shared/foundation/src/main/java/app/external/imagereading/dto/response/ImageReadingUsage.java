package app.external.imagereading.dto.response;

public record ImageReadingUsage(long inputTokens, long outputTokens, long totalTokens) {

  public static ImageReadingUsage empty() {
    return new ImageReadingUsage(0, 0, 0);
  }
}
