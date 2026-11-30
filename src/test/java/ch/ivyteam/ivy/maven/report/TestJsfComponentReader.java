package ch.ivyteam.ivy.maven.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ch.ivyteam.ivy.maven.log.LogCollector;

class TestJsfComponentReader {

  @Test
  void discoversExpectedComponentViews(@TempDir Path project) throws Exception {
    writeView(project, "dialog/example/widgets/Chat/Chat.xhtml", ivyComponent("IvyComponent"));
    writeView(project, "dialog/example/widgets/Chat/Fragment.xhtml", ivyComponent("IvyComponent"));
    writeView(project, "dialog/example/FullPage/FullPage.xhtml", nativeComponent());
    writeView(project, "webContent/resources/widgets/avatar.xhtml", nativeComponent());
    writeView(project, "webContent/layouts/fragment.xhtml", nativeComponent());

    var reader = new JsfComponentReader(project, new LogCollector());

    assertThat(reader.componentViews())
        .containsExactly(
            Path.of("dialog/example/FullPage/FullPage.xhtml"),
            Path.of("dialog/example/widgets/Chat/Chat.xhtml"),
            Path.of("webContent/resources/widgets/avatar.xhtml"));
    assertThat(reader.components()).extracting(JsfComponent::name)
        .containsExactly("example.widgets.Chat", "avatar");
  }

  @Test
  void parsesComponentContract(@TempDir Path project) throws Exception {
    var view = Path.of("dialog/example/widgets/Chat/Chat.xhtml");
    writeView(project, view.toString(), """
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:cc="jakarta.faces.composite">
          <cc:interface componentType="IvyComponent" shortDescription="Chat widget">
            <cc:attribute name="enabled" type="boolean" default="true" required="true"
              shortDescription="Enable chat" />
            <cc:attribute name="onSend" method-signature="void send(java.lang.String)" />
          </cc:interface>
          <cc:implementation />
        </html>
        """);

    var component = new JsfComponentReader(project, new LogCollector()).component(view).orElseThrow();

    assertThat(component.name()).isEqualTo("example.widgets.Chat");
    assertThat(component.namespace()).isEqualTo("http://ivyteam.ch/jsf/component");
    assertThat(component.view()).isEqualTo(view.toString());
    assertThat(component.description()).isEqualTo("Chat widget");
    assertThat(component.attributes()).containsExactly(
        new JsfAttribute("enabled", "boolean", null, "Enable chat", "true", true),
        new JsfAttribute("onSend", null, "void send(java.lang.String)", null, null, false));
  }

  @Test
  void warnsAndSkipsMalformedComponents(@TempDir Path project) throws Exception {
    var log = new LogCollector();
    var broken = Path.of("webContent/resources/widgets/broken.xhtml");
    var working = Path.of("webContent/resources/widgets/working.xhtml");
    writeView(project, broken.toString(), """
        <cc:interface xmlns:cc="jakarta.faces.composite">
          <cc:attribute name="unclosed">
        </cc:interface>
        """);
    writeView(project, working.toString(), nativeComponent());
    var reader = new JsfComponentReader(project, log);

    assertThat(reader.components()).extracting(JsfComponent::name).containsExactly("working");
    assertThat(log.getWarnings()).singleElement().asString()
        .contains("Skipping JSF component metadata", "broken.xhtml");
  }

  private static String ivyComponent(String type) {
    return "<cc:interface xmlns:cc=\"jakarta.faces.composite\" componentType=\"" + type + "\" />";
  }

  private static String nativeComponent() {
    return """
        <!DOCTYPE html>
        <html xmlns="http://www.w3.org/1999/xhtml" xmlns:cc="http://xmlns.jcp.org/jsf/composite">
          <cc:interface />
          <cc:implementation />
        </html>
        """;
  }

  private static void writeView(Path project, String path, String content) throws IOException {
    var file = project.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }
}
