package ch.ivyteam.ivy.maven.validate;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import ch.ivyteam.ivy.Advisor;
import ch.ivyteam.ivy.ProjectDir;

/**
 * Records the Ivy runtime version used by this plugin for workspace validation.
 * Logs the version and marker path, even when the file is already up to date.
 *
 * @since 14.0.3
 */
@Mojo(name = WriteIvyVersionMojo.GOAL, threadSafe = true)
public class WriteIvyVersionMojo extends AbstractMojo {
  public static final String GOAL = "write-ivy-version";

  @Parameter(defaultValue = "${project.basedir}", readonly = true, required = true)
  File basedir;

  @Override
  public void execute() throws MojoExecutionException {
    var file = basedir.toPath().resolve(ProjectDir.TARGET).resolve("ivy-deps").resolve("ivy-version.txt");
    var version = Advisor.instance().getVersion().toRevision();
    var content = (version + "\n").getBytes(StandardCharsets.UTF_8);
    try {
      if (Files.exists(file) && Arrays.equals(Files.readAllBytes(file), content)) {
        getLog().info("Ivy runtime version %s is already recorded in %s".formatted(version, file));
        return;
      }
      Files.createDirectories(file.getParent());
      Files.write(file, content);
      getLog().info("Wrote Ivy runtime version %s to %s".formatted(version, file));
    } catch (IOException ex) {
      throw new MojoExecutionException("Could not write Ivy runtime version %s to %s".formatted(version, file), ex);
    }
  }
}
