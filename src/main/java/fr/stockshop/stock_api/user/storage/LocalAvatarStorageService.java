package fr.stockshop.stock_api.user.storage;

import fr.stockshop.stock_api.common.storage.AvatarStorageService;
import fr.stockshop.stock_api.common.storage.ImageSanitizer;
import fr.stockshop.stock_api.common.storage.ImageSanitizer.SanitizedImage;
import fr.stockshop.stock_api.common.storage.StoragePaths;
import fr.stockshop.stock_api.exception.AvatarFileTooLargeException;
import fr.stockshop.stock_api.exception.AvatarStorageException;
import fr.stockshop.stock_api.exception.UnsupportedAvatarFormatException;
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
public class LocalAvatarStorageService implements AvatarStorageService {

  private static final String PUBLIC_PREFIX = "/uploads/avatars/";

  private final ImageSanitizer imageSanitizer;

  @Value("${app.storage.avatar-directory:uploads/avatars}")
  private String repertoireAvatars;

  @Value("${app.storage.avatar-max-size:5MB}")
  private DataSize tailleMaxAvatar;

  @Override
  public String saveAvatar(UUID utilisateurId, MultipartFile fichier) {
    verifierTaille(fichier);
    Path repertoire = cheminRepertoire();

    try {
      // Format vérifié d'après le contenu réel, métadonnées (dont la position GPS) supprimées.
      SanitizedImage image =
          imageSanitizer
              .sanitize(fichier.getBytes())
              .orElseThrow(UnsupportedAvatarFormatException::new);
      Path fichierCible =
          StoragePaths.resolveInside(repertoire, utilisateurId + "." + image.extension());
      Files.createDirectories(repertoire);
      Files.write(fichierCible, image.content());
      nettoyerAnciensFichiers(utilisateurId, fichierCible);
      return PUBLIC_PREFIX + fichierCible.getFileName();
    } catch (IOException ex) {
      throw new AvatarStorageException(ex);
    }
  }

  @Override
  public void deleteAvatar(String avatarUrl) {
    if (avatarUrl == null || avatarUrl.isBlank()) {
      return;
    }

    String nomFichier = extraireNomFichier(avatarUrl);
    if (nomFichier == null) {
      return;
    }

    try {
      Files.deleteIfExists(StoragePaths.resolveInside(cheminRepertoire(), nomFichier));
    } catch (IOException ex) {
      throw new AvatarStorageException(ex);
    }
  }

  private void verifierTaille(MultipartFile fichier) {
    if (fichier.getSize() > tailleMaxAvatar.toBytes()) {
      throw new AvatarFileTooLargeException();
    }
  }

  private Path cheminRepertoire() {
    return Path.of(repertoireAvatars).toAbsolutePath().normalize();
  }

  private void nettoyerAnciensFichiers(UUID utilisateurId, Path fichierCible) throws IOException {
    String prefixe = utilisateurId + ".";
    try (DirectoryStream<Path> fichiers =
        Files.newDirectoryStream(cheminRepertoire(), prefixe + "*")) {
      for (Path fichierExistant : fichiers) {
        if (!Objects.equals(fichierExistant.getFileName(), fichierCible.getFileName())) {
          Files.deleteIfExists(fichierExistant);
        }
      }
    }
  }

  private String extraireNomFichier(String avatarUrl) {
    int indexDernierSlash = avatarUrl.lastIndexOf('/');
    if (indexDernierSlash < 0 || indexDernierSlash == avatarUrl.length() - 1) {
      return null;
    }
    return avatarUrl.substring(indexDernierSlash + 1);
  }
}
