package fr.stockshop.stock_api.common.storage;

import java.io.IOException;
import java.nio.file.Path;

/** Résolution de chemins de fichiers stockés, confinés à leur répertoire de stockage. */
public final class StoragePaths {

  private StoragePaths() {}

  /**
   * Résout {@code fileName} dans {@code directory} et vérifie que le résultat y reste : un nom
   * contenant {@code ..} ou un séparateur ne peut pas faire écrire ou supprimer un fichier
   * ailleurs.
   *
   * @throws IOException si le chemin obtenu sort du répertoire
   */
  public static Path resolveInside(Path directory, String fileName) throws IOException {
    Path root = directory.toAbsolutePath().normalize();
    Path resolved = root.resolve(fileName).normalize();
    if (!resolved.startsWith(root) || resolved.equals(root)) {
      throw new IOException("Chemin hors du répertoire de stockage : " + fileName);
    }
    return resolved;
  }
}
