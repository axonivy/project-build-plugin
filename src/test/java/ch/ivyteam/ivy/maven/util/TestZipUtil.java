package ch.ivyteam.ivy.maven.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class TestZipUtil {

  private static final String LAUNCHER = "bin/launcher.sh";
  private static final String CONTENT = "#!/bin/sh\n";
  private static final FileTime MODIFIED = FileTime.from(Instant.parse("2024-01-01T12:00:00Z"));

  @TempDir
  Path temp;

  @Test
  void extract_preservesContentsAndTimestamp() throws IOException {
    var target = Files.createDirectory(temp.resolve("target"));

    ZipUtil.extract(createZip(), target);

    assertThat(target.resolve(LAUNCHER)).hasContent(CONTENT);
    assertThat(Files.getLastModifiedTime(target.resolve(LAUNCHER))).isEqualTo(MODIFIED);
    assertThat(target.resolve("configuration")).isEmptyDirectory();
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void extract_preservesPosixPermissions() throws IOException {
    var zipFile = createZip();
    var permissions = PosixFilePermissions.fromString("rwxr-x---");
    try (var archive = FileSystems.newFileSystem(zipFile)) {
      Files.setAttribute(archive.getPath(LAUNCHER), "zip:permissions", permissions);
    }
    var target = Files.createDirectory(temp.resolve("target"));

    ZipUtil.extract(zipFile, target);

    assertThat(Files.getPosixFilePermissions(target.resolve(LAUNCHER))).isEqualTo(permissions);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void extract_doesNotFollowDirectorySymlink() throws IOException {
    var zipFile = createZip();
    var target = Files.createDirectory(temp.resolve("target"));
    var outside = Files.createDirectory(temp.resolve("outside"));
    Files.createSymbolicLink(target.resolve("bin"), outside);

    assertThatThrownBy(() -> ZipUtil.extract(zipFile, target)).isInstanceOf(FileAlreadyExistsException.class);
    assertThat(outside).isEmptyDirectory();
  }

  private Path createZip() throws IOException {
    var zipFile = temp.resolve("archive.zip");
    try (var zip = new ZipOutputStream(Files.newOutputStream(zipFile))) {
      var launcher = new ZipEntry(LAUNCHER);
      launcher.setLastModifiedTime(MODIFIED);
      zip.putNextEntry(launcher);
      zip.write(CONTENT.getBytes(StandardCharsets.UTF_8));
      zip.putNextEntry(new ZipEntry("configuration/"));
    }
    return zipFile;
  }
}
