package fr.stockshop.stock_api;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

/** Images de test réelles (décodables), dont certaines portent des métadonnées à supprimer. */
public final class TestImages {

  /** Texte placé dans les métadonnées : ne doit jamais se retrouver dans un fichier stocké. */
  public static final String SECRET_METADATA = "GPS-48.8566N-2.3522E";

  private TestImages() {}

  public static byte[] png(int width, int height) {
    return encode(drawing(width, height), "png");
  }

  public static byte[] jpeg(int width, int height) {
    return encode(drawing(width, height), "jpeg");
  }

  /**
   * JPEG avec un segment APP1 EXIF (orientation + texte simulant une position GPS) inséré juste
   * après le marqueur SOI.
   */
  public static byte[] jpegWithExif(int width, int height, int orientation) {
    byte[] jpeg = jpeg(width, height);
    byte[] tiff = exifTiff(orientation);
    byte[] exifHeader = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
    int segmentLength = 2 + exifHeader.length + tiff.length;

    ByteBuffer out = ByteBuffer.allocate(jpeg.length + 2 + segmentLength);
    out.put(jpeg, 0, 2); // SOI
    out.put((byte) 0xFF).put((byte) 0xE1);
    out.putShort((short) segmentLength);
    out.put(exifHeader).put(tiff);
    out.put(jpeg, 2, jpeg.length - 2);
    return out.array();
  }

  /**
   * WebP minimal : conteneur RIFF avec un bloc VP8X (indicateur EXIF levé), un bloc VP8L (contenu
   * factice, jamais décodé par l'API) et un bloc EXIF.
   */
  public static byte[] webpWithExif() {
    byte[] vp8x = new byte[10];
    vp8x[0] = 0x08; // Indicateur « EXIF présent ».
    byte[] vp8l = {0x2F, 0, 0, 0, 0, 0x01, 0x02};
    byte[] exif = SECRET_METADATA.getBytes(StandardCharsets.US_ASCII);

    ByteArrayOutputStream chunks = new ByteArrayOutputStream();
    writeChunk(chunks, "VP8X", vp8x);
    writeChunk(chunks, "VP8L", vp8l);
    writeChunk(chunks, "EXIF", exif);
    byte[] body = chunks.toByteArray();

    ByteBuffer out = ByteBuffer.allocate(12 + body.length).order(ByteOrder.LITTLE_ENDIAN);
    out.put("RIFF".getBytes(StandardCharsets.US_ASCII));
    out.putInt(4 + body.length);
    out.put("WEBP".getBytes(StandardCharsets.US_ASCII));
    out.put(body);
    return out.array();
  }

  public static boolean contains(byte[] haystack, String needle) {
    return new String(haystack, StandardCharsets.ISO_8859_1).contains(needle);
  }

  private static BufferedImage drawing(int width, int height) {
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, width, height);
    graphics.setColor(Color.RED);
    graphics.fillRect(0, 0, Math.max(1, width / 4), Math.max(1, height / 4));
    graphics.dispose();
    return image;
  }

  private static byte[] encode(BufferedImage image, String format) {
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(image, format, out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** TIFF big-endian : IFD0 avec l'orientation (0x0112) et une description (0x010E). */
  private static byte[] exifTiff(int orientation) {
    byte[] description = (SECRET_METADATA + "\0").getBytes(StandardCharsets.US_ASCII);
    int ifdOffset = 8;
    int entries = 2;
    int dataOffset = ifdOffset + 2 + entries * 12 + 4;
    ByteBuffer tiff = ByteBuffer.allocate(dataOffset + description.length);
    tiff.put("MM".getBytes(StandardCharsets.US_ASCII)).putShort((short) 42).putInt(ifdOffset);
    tiff.putShort((short) entries);
    // ImageDescription (ASCII), valeur hors de l'entrée.
    tiff.putShort((short) 0x010E).putShort((short) 2).putInt(description.length).putInt(dataOffset);
    // Orientation (SHORT), valeur dans l'entrée.
    tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1);
    tiff.putShort((short) orientation).putShort((short) 0);
    tiff.putInt(0); // Pas d'IFD suivant.
    tiff.put(description);
    return tiff.array();
  }

  private static void writeChunk(ByteArrayOutputStream out, String fourCc, byte[] data) {
    ByteBuffer header = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
    header.put(fourCc.getBytes(StandardCharsets.US_ASCII)).putInt(data.length);
    out.writeBytes(header.array());
    out.writeBytes(data);
    if (data.length % 2 == 1) {
      out.write(0);
    }
  }
}
