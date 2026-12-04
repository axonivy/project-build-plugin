package ch.ivyteam.ivy.maven.project.compare;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.ResolutionScope;

import ch.ivyteam.ivy.project.compare.ProjectCompareService;

@Mojo(name = CompareProjectMojo.GOAL, requiresDependencyResolution = ResolutionScope.COMPILE, threadSafe = true)
public class CompareProjectMojo extends AbstractMojo {

  public static final String GOAL = "compare-project";

  @Override
  public void execute() throws MojoFailureException {
    getLog().info("compare project");
    ProjectCompareService.compares().forEach(l -> getLog().info(l.getClass().getName()));

  }
}
