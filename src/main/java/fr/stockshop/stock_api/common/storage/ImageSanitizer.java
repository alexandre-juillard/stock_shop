package fr.stockshop.stock_api.common.storage;

import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Optional;
import javax.imageio.IIOException;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Vérifie et nettoie une image envoyée par un client avant de la stocker.
 *
 * <ul>
 *   <li>Le format est déterminé d'après le contenu réel du fichier (signature binaire), jamais
 *       d'après le type ou le nom déclarés par le client : un fichier qui n'est pas une image JPEG,
 *       PNG ou WebP est refusé.
 *   <li>Les métadonnées sont supprimées : les photos prises avec un téléphone contiennent souvent
 *       des données EXIF, dont la position GPS du lieu de prise de vue (le domicile, typiquement).
 *       JPEG et PNG sont décodés puis réencodés (seuls les pixels sont conservés, l'orientation
 *       EXIF est appliquée au préalable pour que la photo reste à l'endroit) ; pour WebP, que Java
 *       ne sait pas décoder, les blocs EXIF et XMP sont retirés du conteneur.
 * </ul>
 */
@Component
public class ImageSanitizer {

  /** Garde-fou contre les images très compressées mais énormes une fois décodées. */
  private static final long MAX_PIXELS = 50_000_000L;

  private static final float JPEG_QUALITY = 0.9f;

  private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

  public record SanitizedImage(byte[] content, String extension) {

    public SanitizedImage {
      content = content.clone();
    }

    @Override
    public byte[] content() {
      return content.clone();
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof SanitizedImage(byte[] otherContent, String otherExtension)
          && extension.equals(otherExtension)
          && Arrays.equals(content, otherContent);
    }

    @Override
    public int hashCode() {
      return 31 * extension.hashCode() + Arrays.hashCode(content);
    }

    @Override
    public String toString() {
      return "SanitizedImage[" + extension + ", " + content.length + " octets]";
    }
  }

  /**
   * @return l'image nettoyée et son extension canonique, ou vide si le contenu n'est pas une image
   *     JPEG, PNG ou WebP exploitable
   */
  public Optional<SanitizedImage> sanitize(byte[] content) throws IOException {
    if (isJpeg(content)) {
      return reencode(content, "jpeg", readJpegOrientation(content))
          .map(bytes -> new SanitizedImage(bytes, "jpg"));
    }
    if (isPng(content)) {
      return reencode(content, "png", 1).map(bytes -> new SanitizedImage(bytes, "png"));
    }
    if (isWebp(content)) {
      return stripWebpMetadata(content).map(bytes -> new SanitizedImage(bytes, "webp"));
    }
    return Optional.empty();
  }

  private static boolean isJpeg(byte[] content) {
    return content.length > 3
        && (content[0] & 0xFF) == 0xFF
        && (content[1] & 0xFF) == 0xD8
        && (content[2] & 0xFF) == 0xFF;
  }

  private static boolean isPng(byte[] content) {
    return content.length > PNG_SIGNATURE.length
        && Arrays.equals(content, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length);
  }

  private static boolean isWebp(byte[] content) {
    return content.length >= 12
        && ascii(content, 0, 4).equals("RIFF")
        && ascii(content, 8, 4).equals("WEBP");
  }

  private static String ascii(byte[] content, int offset, int length) {
    return new String(content, offset, length, StandardCharsets.US_ASCII);
  }

  // ---------------------------------------------------------------- JPEG / PNG

  private static Optional<byte[]> reencode(byte[] content, String format, int orientation)
      throws IOException {
    BufferedImage image;
    try {
      Optional<BufferedImage> decoded = decode(content, format);
      if (decoded.isEmpty()) {
        return Optional.empty();
      }
      image = decoded.get();
    } catch (IIOException | IllegalArgumentException _) {
      // Fichier corrompu, ou variante non prise en charge (JPEG CMYK...) : refusé.
      return Optional.empty();
    }

    boolean keepAlpha = "png".equals(format) && image.getColorModel().hasAlpha();
    BufferedImage normalized = applyOrientation(image, orientation, keepAlpha);

    ByteArrayOutputStream output = new ByteArrayOutputStream();
    if ("jpeg".equals(format)) {
      writeJpeg(normalized, output);
    } else if (!ImageIO.write(normalized, "png", output)) {
      return Optional.empty();
    }
    return Optional.of(output.toByteArray());
  }

  private static Optional<BufferedImage> decode(byte[] content, String format) throws IOException {
    try (ImageInputStream input =
        ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
      Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format);
      if (input == null || !readers.hasNext()) {
        return Optional.empty();
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(input, true, true);
        long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
        if (pixels <= 0 || pixels > MAX_PIXELS) {
          return Optional.empty();
        }
        return Optional.ofNullable(reader.read(0));
      } finally {
        reader.dispose();
      }
    }
  }

  private static void writeJpeg(BufferedImage image, ByteArrayOutputStream output)
      throws IOException {
    ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
    try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
      writer.setOutput(stream);
      ImageWriteParam param = writer.getDefaultWriteParam();
      param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
      param.setCompressionQuality(JPEG_QUALITY);
      writer.write(null, new IIOImage(image, null, null), param);
    } finally {
      writer.dispose();
    }
  }

  /**
   * Redessine l'image dans une nouvelle image sans métadonnées, en appliquant l'orientation EXIF
   * (valeurs 1 à 8) : sans cela, une photo prise téléphone tourné apparaîtrait couchée une fois
   * l'information d'orientation supprimée.
   */
  static BufferedImage applyOrientation(BufferedImage source, int orientation, boolean keepAlpha) {
    int width = source.getWidth();
    int height = source.getHeight();
    boolean swapsDimensions = orientation >= 5 && orientation <= 8;
    // Translations en double : les dimensions d'une image tiennent sans perte dans un double.
    double w = width;
    double h = height;
    AffineTransform transform =
        switch (orientation) {
          case 2 -> new AffineTransform(-1.0, 0.0, 0.0, 1.0, w, 0.0);
          case 3 -> new AffineTransform(-1.0, 0.0, 0.0, -1.0, w, h);
          case 4 -> new AffineTransform(1.0, 0.0, 0.0, -1.0, 0.0, h);
          case 5 -> new AffineTransform(0.0, 1.0, 1.0, 0.0, 0.0, 0.0);
          case 6 -> new AffineTransform(0.0, 1.0, -1.0, 0.0, h, 0.0);
          case 7 -> new AffineTransform(0.0, -1.0, -1.0, 0.0, h, w);
          case 8 -> new AffineTransform(0.0, -1.0, 1.0, 0.0, 0.0, w);
          default -> new AffineTransform();
        };

    BufferedImage target =
        new BufferedImage(
            swapsDimensions ? height : width,
            swapsDimensions ? width : height,
            keepAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = target.createGraphics();
    try {
      graphics.drawImage(source, transform, null);
    } finally {
      graphics.dispose();
    }
    return target;
  }

  /**
   * Lit l'orientation (tag EXIF 0x0112) dans le segment APP1 d'un JPEG. Toute structure inattendue
   * donne 1 (pas de rotation) : l'image reste utilisable, seulement peut-être mal orientée.
   */
  static int readJpegOrientation(byte[] jpeg) {
    try {
      int offset = 2;
      while (offset > 0 && offset + 4 <= jpeg.length && (jpeg[offset] & 0xFF) == 0xFF) {
        int marker = jpeg[offset + 1] & 0xFF;
        int segmentLength = ((jpeg[offset + 2] & 0xFF) << 8) | (jpeg[offset + 3] & 0xFF);
        int dataStart = offset + 4;
        int dataEnd = dataStart + segmentLength - 2;
        if (marker == 0xE1
            && segmentLength >= 8
            && dataEnd <= jpeg.length
            && ascii(jpeg, dataStart, 6).equals("Exif\0\0")) {
          return readTiffOrientation(jpeg, dataStart + 6, dataEnd);
        }
        offset = nextJpegSegment(jpeg, marker, segmentLength, dataEnd);
      }
    } catch (IndexOutOfBoundsException _) {
      return 1;
    }
    return 1;
  }

  /**
   * @return la position du segment suivant, ou -1 s'il n'y a plus de métadonnées à lire (début des
   *     données d'image, fin de fichier) ou si la longueur du segment est incohérente
   */
  private static int nextJpegSegment(byte[] jpeg, int marker, int segmentLength, int dataEnd) {
    boolean imageDataStarts = marker == 0xDA || marker == 0xD9;
    boolean invalidLength = segmentLength < 2 || dataEnd > jpeg.length;
    return imageDataStarts || invalidLength ? -1 : dataEnd;
  }

  private static int readTiffOrientation(byte[] data, int tiffStart, int end) {
    if (tiffStart + 8 > end) {
      return 1;
    }
    ByteOrder order =
        switch (ascii(data, tiffStart, 2)) {
          case "II" -> ByteOrder.LITTLE_ENDIAN;
          case "MM" -> ByteOrder.BIG_ENDIAN;
          default -> null;
        };
    if (order == null) {
      return 1;
    }
    ByteBuffer tiff = ByteBuffer.wrap(data, tiffStart, end - tiffStart).slice().order(order);
    int ifdOffset = tiff.getInt(4);
    if (ifdOffset < 8 || ifdOffset + 2 > tiff.limit()) {
      return 1;
    }
    int entryCount = Short.toUnsignedInt(tiff.getShort(ifdOffset));
    for (int i = 0; i < entryCount; i++) {
      int entry = ifdOffset + 2 + i * 12;
      if (entry + 12 > tiff.limit()) {
        return 1;
      }
      if (Short.toUnsignedInt(tiff.getShort(entry)) == 0x0112) {
        int orientation = Short.toUnsignedInt(tiff.getShort(entry + 8));
        return orientation >= 1 && orientation <= 8 ? orientation : 1;
      }
    }
    return 1;
  }

  // ---------------------------------------------------------------- WebP

  /**
   * Reconstruit le conteneur RIFF sans ses blocs EXIF et XMP, et retire les indicateurs
   * correspondants du bloc VP8X. Le flux d'image lui-même n'est pas modifié.
   */
  static Optional<byte[]> stripWebpMetadata(byte[] webp) {
    ByteBuffer input = ByteBuffer.wrap(webp).order(ByteOrder.LITTLE_ENDIAN);
    long declaredSize = Integer.toUnsignedLong(input.getInt(4));
    if (declaredSize + 8 > webp.length || declaredSize < 4) {
      return Optional.empty();
    }
    int end = (int) declaredSize + 8;

    ByteArrayOutputStream chunks = new ByteArrayOutputStream();
    boolean hasImageData = false;
    int offset = 12;
    while (offset < end) {
      if (offset + 8 > end) {
        return Optional.empty();
      }
      String fourCc = ascii(webp, offset, 4);
      long chunkSize = Integer.toUnsignedLong(input.getInt(offset + 4));
      long paddedSize = chunkSize + (chunkSize & 1);
      if (offset + 8 + paddedSize > end) {
        return Optional.empty();
      }
      int chunkEnd = offset + 8 + (int) paddedSize;

      if (!isWebpMetadataChunk(fourCc)) {
        chunks.writeBytes(copyWebpChunk(webp, offset, chunkEnd, fourCc));
        hasImageData |= isWebpImageChunk(fourCc);
      }
      offset = chunkEnd;
    }
    if (!hasImageData) {
      return Optional.empty();
    }

    byte[] body = chunks.toByteArray();
    ByteBuffer output = ByteBuffer.allocate(12 + body.length).order(ByteOrder.LITTLE_ENDIAN);
    output.put("RIFF".getBytes(StandardCharsets.US_ASCII));
    output.putInt(4 + body.length);
    output.put("WEBP".getBytes(StandardCharsets.US_ASCII));
    output.put(body);
    return Optional.of(output.array());
  }

  private static boolean isWebpMetadataChunk(String fourCc) {
    return fourCc.equals("EXIF") || fourCc.equals("XMP ");
  }

  private static boolean isWebpImageChunk(String fourCc) {
    return fourCc.equals("VP8 ") || fourCc.equals("VP8L") || fourCc.equals("ANMF");
  }

  /** Copie d'un bloc ; pour VP8X, les indicateurs de métadonnées supprimées sont retirés. */
  private static byte[] copyWebpChunk(byte[] webp, int offset, int chunkEnd, String fourCc) {
    byte[] chunk = Arrays.copyOfRange(webp, offset, chunkEnd);
    if (fourCc.equals("VP8X") && chunk.length > 8) {
      chunk[8] &= (byte) ~0x0C; // Indicateurs « EXIF présent » (0x08) et « XMP présent » (0x04).
    }
    return chunk;
  }
}
