package fr.stockshop.stock_api.common.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StoragePathsTest {

  @TempDir Path directory;

  @Test
  void fileNameIsResolvedInsideDirectory() throws IOException {
    Path resolved = StoragePaths.resolveInside(directory, "abc.jpg");

    assertThat(resolved).isEqualTo(directory.toAbsolutePath().normalize().resolve("abc.jpg"));
  }

  @Test
  void pathEscapingDirectoryIsRejected() {
    assertThatThrownBy(() -> StoragePaths.resolveInside(directory, "../secret.txt"))
        .isInstanceOf(IOException.class);
    assertThatThrownBy(() -> StoragePaths.resolveInside(directory, "a/../../secret.txt"))
        .isInstanceOf(IOException.class);
    assertThatThrownBy(() -> StoragePaths.resolveInside(directory, ".."))
        .isInstanceOf(IOException.class);
    assertThatThrownBy(() -> StoragePaths.resolveInside(directory, "."))
        .isInstanceOf(IOException.class);
  }
}
