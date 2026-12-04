package fr.stockshop.stock_api.product.storage;

import fr.stockshop.stock_api.common.storage.ImageSanitizer;
import fr.stockshop.stock_api.common.storage.ImageSanitizer.SanitizedImage;
import fr.stockshop.stock_api.common.storage.ProductPhotoStorageService;
import fr.stockshop.stock_api.common.storage.StoragePaths;
import fr.stockshop.stock_api.exception.ProductPhotoFileTooLargeException;
import fr.stockshop.stock_api.exception.ProductPhotoStorageException;
import fr.stockshop.stock_api.exception.UnsupportedProductPhotoFormatException;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class LocalProductPhotoStorageService implements ProductPhotoStorageService {

  private static final String PUBLIC_PREFIX = "/uploads/products/";

  private final ImageSanitizer imageSanitizer;

  @Value("${app.storage.product-photo-directory:uploads/products}")
  private String photosDirectory;

  @Value("${app.storage.product-photo-max-size:5MB}")
  private DataSize maxPhotoSize;

  @Override
  public String savePhoto(UUID productId, MultipartFile file) {
    validateSize(file);
    Path directory = resolveDirectory();

    try {
      // Format vérifié d'après le contenu réel, métadonnées (dont la position GPS) supprimées.
      SanitizedImage image =
          imageSanitizer
              .sanitize(file.getBytes())
              .orElseThrow(UnsupportedProductPhotoFormatException::new);
      Path targetFile = StoragePaths.resolveInside(directory, productId + "." + image.extension());
      Files.createDirectories(directory);
      Files.write(targetFile, image.content());
      cleanupOldFiles(productId, targetFile);
      return PUBLIC_PREFIX + targetFile.getFileName();
    } catch (IOException ex) {
      throw new ProductPhotoStorageException(ex);
    }
  }

  @Override
  public void deletePhoto(String photoUrl) {
    if (photoUrl == null || photoUrl.isBlank()) {
      return;
    }

    String fileName = extractFileName(photoUrl);
    if (fileName == null) {
      return;
    }

    try {
      Files.deleteIfExists(StoragePaths.resolveInside(resolveDirectory(), fileName));
    } catch (IOException ex) {
      throw new ProductPhotoStorageException(ex);
    }
  }

  private void validateSize(MultipartFile file) {
    if (file.getSize() > maxPhotoSize.toBytes()) {
      throw new ProductPhotoFileTooLargeException();
    }
  }

  private Path resolveDirectory() {
    return Path.of(photosDirectory).toAbsolutePath().normalize();
  }

  private void cleanupOldFiles(UUID productId, Path targetFile) throws IOException {
    String prefix = productId + ".";
    try (DirectoryStream<Path> existingFiles =
        Files.newDirectoryStream(resolveDirectory(), prefix + "*")) {
      for (Path existingFile : existingFiles) {
        if (!Objects.equals(existingFile.getFileName(), targetFile.getFileName())) {
          Files.deleteIfExists(existingFile);
        }
      }
    }
  }

  private String extractFileName(String photoUrl) {
    int lastSlashIndex = photoUrl.lastIndexOf('/');
    if (lastSlashIndex < 0 || lastSlashIndex == photoUrl.length() - 1) {
      return null;
    }
    return photoUrl.substring(lastSlashIndex + 1);
  }
}
