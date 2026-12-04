package fr.stockshop.stock_api.common.storage;

import static org.assertj.core.api.Assertions.assertThat;

import fr.stockshop.stock_api.TestImages;
import fr.stockshop.stock_api.common.storage.ImageSanitizer.SanitizedImage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageSanitizerTest {

  private final ImageSanitizer sanitizer = new ImageSanitizer();

  @Test
  void jpegMetadataIsRemovedAndOrientationIsApplied() throws Exception {
    // Orientation 6 : photo prise téléphone tourné, à pivoter de 90° pour être affichée.
    byte[] original = TestImages.jpegWithExif(40, 20, 6);
    assertThat(TestImages.contains(original, TestImages.SECRET_METADATA)).isTrue();

    SanitizedImage sanitized = sanitizer.sanitize(original).orElseThrow();

    assertThat(sanitized.extension()).isEqualTo("jpg");
    assertThat(TestImages.contains(sanitized.content(), TestImages.SECRET_METADATA)).isFalse();
    assertThat(TestImages.contains(sanitized.content(), "Exif")).isFalse();
    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(sanitized.content()));
    assertThat(decoded.getWidth()).isEqualTo(20);
    assertThat(decoded.getHeight()).isEqualTo(40);
  }

  @Test
  void orientationIsReadFromExifSegment() {
    assertThat(ImageSanitizer.readJpegOrientation(TestImages.jpegWithExif(4, 4, 8))).isEqualTo(8);
    assertThat(ImageSanitizer.readJpegOrientation(TestImages.jpeg(4, 4))).isEqualTo(1);
  }

  @Test
  void pngIsReencodedWithoutTextChunks() throws Exception {
    byte[] original = withPngTextChunk(TestImages.png(8, 6));
    assertThat(TestImages.contains(original, TestImages.SECRET_METADATA)).isTrue();

    SanitizedImage sanitized = sanitizer.sanitize(original).orElseThrow();

    assertThat(sanitized.extension()).isEqualTo("png");
    assertThat(TestImages.contains(sanitized.content(), TestImages.SECRET_METADATA)).isFalse();
    BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(sanitized.content()));
    assertThat(decoded.getWidth()).isEqualTo(8);
    assertThat(decoded.getHeight()).isEqualTo(6);
  }

  @Test
  void webpExifChunkIsRemovedAndFlagCleared() throws Exception {
    byte[] original = TestImages.webpWithExif();

    SanitizedImage sanitized = sanitizer.sanitize(original).orElseThrow();

    assertThat(sanitized.extension()).isEqualTo("webp");
    byte[] content = sanitized.content();
    assertThat(TestImages.contains(content, TestImages.SECRET_METADATA)).isFalse();
    assertThat(TestImages.contains(content, "EXIF")).isFalse();
    assertThat(TestImages.contains(content, "VP8L")).isTrue();
    // Taille RIFF cohérente et indicateur EXIF du bloc VP8X retiré.
    ByteBuffer buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
    assertThat(buffer.getInt(4)).isEqualTo(content.length - 8);
    assertThat(new String(content, 12, 4, StandardCharsets.US_ASCII)).isEqualTo("VP8X");
    assertThat(content[20] & 0x08).isZero();
  }

  @Test
  void fileDeclaredAsImageButWithOtherContentIsRejected() throws Exception {
    assertThat(sanitizer.sanitize("<?php echo 'x'; ?>".getBytes(StandardCharsets.UTF_8))).isEmpty();
    assertThat(sanitizer.sanitize(new byte[] {(byte) 0x89, 'P', 'N', 'G'})).isEmpty();
    assertThat(sanitizer.sanitize(new byte[0])).isEmpty();
  }

  @Test
  void truncatedImagesAreRejected() throws Exception {
    byte[] png = TestImages.png(8, 8);
    byte[] truncatedPng = java.util.Arrays.copyOf(png, png.length / 2);
    assertThat(sanitizer.sanitize(truncatedPng)).isEmpty();

    byte[] webp = TestImages.webpWithExif();
    byte[] truncatedWebp = java.util.Arrays.copyOf(webp, webp.length - 6);
    assertThat(sanitizer.sanitize(truncatedWebp)).isEmpty();
  }

  /** Insère un bloc tEXt (métadonnée texte) juste après l'en-tête IHDR d'un PNG. */
  private static byte[] withPngTextChunk(byte[] png) {
    byte[] data = ("Comment\0" + TestImages.SECRET_METADATA).getBytes(StandardCharsets.ISO_8859_1);
    byte[] type = "tEXt".getBytes(StandardCharsets.US_ASCII);
    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
    crc.update(type);
    crc.update(data);

    int insertAt = 8 + 8 + 13 + 4; // Signature + en-tête IHDR + données IHDR + CRC.
    ByteBuffer out = ByteBuffer.allocate(png.length + 12 + data.length);
    out.put(png, 0, insertAt);
    out.putInt(data.length).put(type).put(data).putInt((int) crc.getValue());
    out.put(png, insertAt, png.length - insertAt);
    return out.array();
  }
}
