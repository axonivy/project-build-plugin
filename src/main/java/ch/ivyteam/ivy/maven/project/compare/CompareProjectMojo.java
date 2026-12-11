package ch.ivyteam.ivy.maven.project.compare;

import java.nio.file.Path;

import javax.inject.Inject;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;

import ch.ivyteam.ivy.project.compare.ProjectCompareService;
import ch.ivyteam.ivy.project.model.basic.BasicProject;
import ch.ivyteam.ivy.project.model.basic.BasicProjectBuilder;

@Mojo(name = CompareProjectMojo.GOAL, threadSafe = true)
public class CompareProjectMojo extends AbstractMojo {

  public static final String GOAL = "compare-project";

  @Parameter(property = "project", required = true, readonly = true)
  MavenProject project;

  @Parameter(defaultValue = "${repositorySystemSession}", readonly = true)
  RepositorySystemSession repositorySession;

  @Inject
  private RepositorySystem repositorySystem;

  /**
   * Path to the old project to compare against. Mutually exclusive with {@link #oldProjectCoordinates}.
   */
  @Parameter
  Path oldProject;

  /**
   * Maven coordinates of the old project to compare against. The project is resolved via maven and
   * its path in the local repository is compared. Mutually exclusive with {@link #oldProject}.
   */
  @Parameter
  MavenCoordinates oldProjectCoordinates;

  @Override
  public void execute() throws MojoExecutionException {
    getLog().info("compare project");
    ProjectCompareService.compares().forEach(l -> getLog().info(l.getClass().getName()));
    var pNew = toProject(project).build();
    var result = ProjectCompareService.compare(pNew, resolveOldProject());
    for (var msg : result.messages()) {
      getLog().warn(msg);
    }
  }

  private Path resolveOldProject() throws MojoExecutionException {
    if (oldProject != null && oldProjectCoordinates != null) {
      throw new MojoExecutionException("Set either oldProject or oldProjectCoordinates, not both.");
    }
    if (oldProjectCoordinates != null) {
      return resolveOldProjectArtifact(oldProjectCoordinates);
    }
    if (oldProject == null) {
      throw new MojoExecutionException("Set either oldProject or oldProjectCoordinates.");
    }
    return oldProject;
  }

  @SuppressWarnings("deprecation")
  private Path resolveOldProjectArtifact(MavenCoordinates coords) throws MojoExecutionException {
    if (coords.groupId == null || coords.artifactId == null || coords.version == null) {
      throw new MojoExecutionException("oldProjectCoordinates requires groupId, artifactId and version.");
    }
    var artifact = new DefaultArtifact(coords.groupId, coords.artifactId, "", "iar", coords.version);
    var request = new ArtifactRequest();
    request.setArtifact(artifact);
    request.setRepositories(project.getRemoteProjectRepositories());
    try {
      return repositorySystem.resolveArtifact(repositorySession, request).getArtifact().getFile().toPath();
    } catch (ArtifactResolutionException e) {
      throw new MojoExecutionException("Failed to resolve old project " + artifact, e);
    }
  }

  private static BasicProjectBuilder toProject(MavenProject p) {
    return BasicProject.create()
        .id(p.getId())
        .name(p.getName())
        .path(p.getBasedir().toPath());
  }

  /**
   * Maven coordinates (groupId, artifactId, version) of an Axon Ivy project (packaging iar).
   */
  public static class MavenCoordinates {
    String groupId;
    String artifactId;
    String version;
  }
}
