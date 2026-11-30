package ch.ivyteam.ivy.maven.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

import javax.tools.ToolProvider;

import org.apache.maven.api.plugin.testing.InjectMojo;
import org.apache.maven.api.plugin.testing.MojoTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import ch.ivyteam.ivy.maven.extension.ProjectExtension;
import ch.ivyteam.ivy.process.model.element.event.start.CallSubStart;
import ch.ivyteam.ivy.process.model.value.ProcessName;
import ch.ivyteam.ivy.process.model.value.scripting.VariableDesc;

@MojoTest
@ExtendWith(ProjectExtension.class)
public class TestComponentsMojo {

  private ComponentsMojo mojo;

  @BeforeEach
  @InjectMojo(goal = ComponentsMojo.GOAL)
  void beforeEach(ComponentsMojo components) {
    this.mojo = components;
    this.mojo.loader = testLoader();
  }

  public static Function<String, Type> testLoader() {
    return typeName -> {
      try {
        return TestComponentsMojo.class.getClassLoader().loadClass(typeName);
      } catch (ClassNotFoundException ex) {
        throw new RuntimeException("Failed to load " + typeName, ex);
      }
    };
  }

  @Test
  void execute() throws Exception {
    mojo.skipComponentsReport = false;
    mojo.execute();

    var process = Files.readString(mojo.componentReportDir.resolve("process.json"));
    var ui = Files.readString(mojo.componentReportDir.resolve("ui.json"));
    assertThat(process).contains("\"elements\"");
    assertThat(ui).contains("\"elements\"");
  }

  @Test
  void processReader() {
    Path base = mojo.mavenProject.getBasedir().toPath();
    var reader = new ProcessReader(base);
    var name = reader.nameOf(base.resolve("process/mySpace/myProcess.p.json"));
    assertThat(name.getSimpleName()).isEqualTo("myProcess");
    assertThat(name.getPath()).isEqualTo("mySpace");
  }

  @Test
  void transientFieldsWithGettersAreReported() throws Exception {
    var processFile = mojo.mavenProject.getBasedir().toPath().resolve("process/myFunction.p.json");
    try (var in = Files.newInputStream(processFile)) {
      var process = ProcessReader.readProcess(in, new ProcessName("myFunction", ""));
      var start = process.search().type(CallSubStart.class).findOne();
      start.setSignature(start.getSignature()
          .setInputParameters(List.of(new VariableDesc("data", NewMail.class.getName()))));

      var reporter = new JsonReporter(testLoader(), mojo.getLog());
      reporter.callables(Stream.of(start));
      var json = reporter.finish();
      var dataRef = json.get("elements").get(0).get("param").get("properties").get("data").get("$ref").asString();
      var definitionName = dataRef.substring(dataRef.lastIndexOf('/') + 1);
      var properties = json.get("$defs").get(definitionName).get("properties");
      assertThat(properties.propertyNames()).containsExactly("subject");
      assertThat(properties.get("subject").get("type").asString()).isEqualTo("string");
    }
  }

  public static class NewMail extends ch.ivyteam.ivy.scripting.objects.CompositeObject {
    private transient String subject;

    public String getSubject() {
      return subject;
    }

    public void setSubject(String subject) {
      this.subject = subject;
    }
  }

  @Test
  void repeatedProjectTypesShareDefinitions(@TempDir Path temp) throws Exception {
    var source = temp.resolve("Person.java");
    Files.writeString(source, """
        package example;
        public class Person {
          public Address address;
          public static class Address {
            public String street;
          }
        }
        """);
    var deliverySource = temp.resolve("Delivery.java");
    Files.writeString(deliverySource, """
        package example;
        public class Delivery {
          public Person.Address address;
        }
        """);
    var classes = Files.createDirectory(temp.resolve("classes"));
    var compiler = ToolProvider.getSystemJavaCompiler();
    assertThat(compiler).isNotNull();
    assertThat(compiler.run(null, null, null, "-d", classes.toString(), source.toString(), deliverySource.toString()))
        .isZero();
    mojo.mavenProject.getBuild().setOutputDirectory(classes.toString());

    var productionMojo = new ComponentsMojo();
    productionMojo.mavenProject = mojo.mavenProject;
    productionMojo.session = mojo.session;
    productionMojo.projectBuilder = mojo.projectBuilder;

    var processFile = mojo.mavenProject.getBasedir().toPath().resolve("process/myFunction.p.json");
    try (var in = Files.newInputStream(processFile)) {
      var process = ProcessReader.readProcess(in, new ProcessName("myFunction", ""));
      var start = process.search().type(CallSubStart.class).findOne();
      start.setSignature(start.getSignature()
          .setInputParameters(List.of(
              new VariableDesc("personIn", "example.Person"),
              new VariableDesc("deliveryIn", "example.Delivery")))
          .setOutputParameters(List.of(new VariableDesc("personOut", "example.Person"))));

      var reporter = new JsonReporter(productionMojo.loader, productionMojo.getLog());
      reporter.callables(Stream.of(start));
      var json = reporter.finish();
      var element = json.get("elements").get(0);
      assertThat(json.get("$defs").propertyNames()).containsExactlyInAnyOrder("Person", "Address", "Delivery");
      assertThat(element.get("param").get("properties").get("personIn").get("$ref").asString())
          .isEqualTo("#/$defs/Person");
      assertThat(element.get("param").get("properties").get("deliveryIn").get("$ref").asString())
          .isEqualTo("#/$defs/Delivery");
      assertThat(element.get("result").get("properties").get("personOut").get("$ref").asString())
          .isEqualTo("#/$defs/Person");
      assertThat(json.get("$defs").get("Person").get("properties").get("address").get("$ref").asString())
          .isEqualTo("#/$defs/Address");
      assertThat(json.get("$defs").get("Delivery").get("properties").get("address").get("$ref").asString())
          .isEqualTo("#/$defs/Address");
    }
  }
}
