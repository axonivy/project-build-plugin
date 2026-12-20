package ch.ivyteam.ivy.maven.util;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.ProviderNotFoundException;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.Map;

public interface ZipUtil {

  static void extract(Path zipFile, Path target) throws IOException {
    // ZIP FS exposes the UNIX permissions needed by the engine's launch scripts.
    try (var archive = FileSystems.newFileSystem(zipFile, Map.of("accessMode", "readOnly"))) {
      var posix = Files.getFileStore(target).supportsFileAttributeView(PosixFileAttributeView.class);
      extractDirectory(archive.getPath("/"), target.toAbsolutePath(), posix);
    } catch (DirectoryIteratorException ex) {
      throw ex.getCause();
    } catch (InvalidPathException | ProviderNotFoundException ex) {
      throw new IOException("Cannot extract ZIP archive '" + zipFile + "'.", ex);
    }
  }

  private static void extractDirectory(Path source, Path target, boolean posix) throws IOException {
    try (var entries = Files.newDirectoryStream(source)) {
      for (var entry : entries) {
        var name = entry.getFileName().toString();
        var destination = target.resolve(name);
        // ZIP FS rejects dot segments. Each remaining name must map to one local child.
        if (!target.equals(destination.getParent()) || !name.equals(destination.getFileName().toString())) {
          throw new IOException("Invalid ZIP entry: " + entry);
        }
        var attrs = Files.readAttributes(entry, BasicFileAttributes.class);
        if (attrs.isDirectory()) {
          if (!Files.isDirectory(destination, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(destination);
          }
          extractDirectory(entry, destination, posix);
          Files.setLastModifiedTime(destination, attrs.lastModifiedTime());
        } else {
          Files.copy(entry, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        }
        if (posix) {
          var permissions = Files.getAttribute(entry, "zip:permissions");
          if (permissions != null) {
            Files.setAttribute(destination, "posix:permissions", permissions);
          }
        }
      }
    }
  }
}
