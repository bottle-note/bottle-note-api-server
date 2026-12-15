package app.bottlenote.vision.service.photo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("[unit] [service] EXIF 회전 방향 읽기")
class ExifOrientationTest {
  private static final byte FF = (byte) 0xFF;

  @Test
  @DisplayName("APP1이 EXIF 표식보다 짧으면 뒤따르는 바이트를 표식으로 읽지 않고 기본 방향을 돌려준다")
  void 짧은_APP1은_기본_방향이다() {
    // APP1 길이 6(내용 "Exif") 뒤에 0 두 개가 이어져 세그먼트 밖까지 읽으면 표식이 완성된다
    byte[] jpeg = {FF, (byte) 0xD8, FF, (byte) 0xE1, 0, 6, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M'};

    assertThat(ExifOrientation.read(jpeg)).isEqualTo(ExifOrientation.NORMAL);
  }

  @Test
  @DisplayName("IFD 오프셋에 2를 더하면 int를 넘는 값이어도 기본 방향을 돌려준다")
  void 넘치는_IFD_오프셋은_기본_방향이다() {
    byte[] jpeg = {
      FF,
      (byte) 0xD8,
      FF,
      (byte) 0xE1,
      0,
      16,
      'E',
      'x',
      'i',
      'f',
      0,
      0,
      'M',
      'M',
      0,
      42,
      0x7F,
      FF,
      FF,
      FF
    };

    assertThat(ExifOrientation.read(jpeg)).isEqualTo(ExifOrientation.NORMAL);
  }

  @Test
  @DisplayName("정상 EXIF의 회전 방향은 그대로 읽는다")
  void 정상_EXIF의_방향을_읽는다() {
    byte[] jpeg = {
      FF,
      (byte) 0xD8,
      FF,
      (byte) 0xE1,
      0,
      30,
      'E',
      'x',
      'i',
      'f',
      0,
      0,
      'M',
      'M',
      0,
      42,
      0,
      0,
      0,
      8,
      0,
      1,
      0x01,
      0x12,
      0,
      3,
      0,
      0,
      0,
      1,
      0,
      6,
      0,
      0
    };

    assertThat(ExifOrientation.read(jpeg)).isEqualTo(6);
  }
}
