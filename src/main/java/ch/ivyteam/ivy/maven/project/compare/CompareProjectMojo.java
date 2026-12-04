package ch.ivyteam.ivy.maven.project.compare;

import java.nio.file.Path;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

import ch.ivyteam.ivy.project.compare.ProjectCompareService;
import ch.ivyteam.ivy.project.model.basic.BasicProject;
import ch.ivyteam.ivy.project.model.basic.BasicProjectBuilder;

@Mojo(name = CompareProjectMojo.GOAL, requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public class CompareProjectMojo extends AbstractMojo {

  public static final String GOAL = "compare-project";

  @Parameter(property = "project", required = true, readonly = true)
  MavenProject project;

  @Parameter(required = true)
  Path oldProject;

  @Override
  public void execute() throws MojoFailureException {
    getLog().info("compare project");
    ProjectCompareService.compares().forEach(l -> getLog().info(l.getClass().getName()));
    var pNew = toProject(project).build();
    var result = ProjectCompareService.compare(pNew, oldProject);
    for (var msg : result.messages()) {
      getLog().warn(msg);
    }
  }

  private static BasicProjectBuilder toProject(MavenProject p) {
    return BasicProject.create()
        .id(p.getId())
        .name(p.getName())
        .path(p.getBasedir().toPath());
  }
}
