package ch.ivyteam.ivy.maven.validate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ch.ivyteam.ivy.Advisor;
import ch.ivyteam.ivy.maven.log.LogCollector;

class TestWriteIvyVersionMojo {
  @TempDir
  Path project;

  private final WriteIvyVersionMojo mojo = new WriteIvyVersionMojo();

  @BeforeEach
  void setUp() {
    mojo.basedir = project.toFile();
  }

  @Test
  void writesAndUpdatesTheRuntimeVersion() throws Exception {
    var marker = project.resolve("target/ivy-deps/ivy-version.txt");
    var version = Advisor.instance().getVersion().toRevision();
    var log = new LogCollector();
    mojo.setLog(log);

    mojo.execute();
    assertThat(Files.readString(marker)).isEqualTo(version + "\n");

    mojo.execute();
    Files.writeString(marker, "stale");
    mojo.execute();
    assertThat(Files.readString(marker)).isEqualTo(version + "\n");

    var written = "Wrote Ivy runtime version %s to %s".formatted(version, marker);
    assertThat(log.getInfos()).extracting(Object::toString)
        .containsExactly(written, "Ivy runtime version %s is already recorded in %s".formatted(version, marker), written);
  }

  @Test
  void reportsWriteFailure() throws Exception {
    Files.createFile(project.resolve("target"));

    assertThatThrownBy(mojo::execute)
        .isInstanceOf(MojoExecutionException.class)
        .hasMessageContaining("Could not write Ivy runtime version");
  }
}
