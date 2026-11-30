package ch.ivyteam.ivy.maven.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import ch.ivyteam.ivy.maven.log.LogCollector;
import ch.ivyteam.ivy.process.model.Process;
import ch.ivyteam.ivy.process.model.element.activity.ProgramInterface;
import ch.ivyteam.ivy.process.model.element.event.start.CallSubStart;
import ch.ivyteam.ivy.process.model.element.value.bean.JavaClass;
import ch.ivyteam.ivy.process.model.value.ProcessName;
import ch.ivyteam.ivy.process.model.value.scripting.VariableDesc;
import ch.ivyteam.ivy.process.program.activity.ProgramExecutor;
import ch.ivyteam.ivy.process.program.config.ProgramConfigProvider;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

class TestJsonReporter {

  @Test
  void process_subProcess() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var json = reportCallables(process);

    var elements = json.get("elements");
    assertThat(elements).hasSize(1);
    var caller = elements.get(0);
    assertThat(caller.get("type").asString())
        .isEqualTo("SubProcessCall");
    assertThat(caller.get("name").asString())
        .isEqualTo("userInfo()");
    assertThat(caller.get("description").asString())
        .isEqualTo("lookup user information");
    assertThat(caller.get("tags"))
        .isInstanceOf(ArrayNode.class)
        .hasSize(1);
    assertThat(caller.get("tags").get(0).asString())
        .isEqualTo("connector");
    assertThat(caller.get("config").get("processCall").asString())
        .isEqualTo("myFunction:call(Integer)");

    var params = (ObjectNode) caller.get("param").get("properties");
    assertThat(params.propertyNames())
        .containsExactly("userId");

    var result = (ObjectNode) caller.get("result").get("properties");
    assertThat(result.propertyNames())
        .containsExactly("firstName", "lastName");
  }

  @Test
  void process_typeRefs() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var start = process.search().type(CallSubStart.class).findOne();
    var updated = start.getSignature()
        .setInputParameters(List.of(new VariableDesc("user", MyPerson.class.getName())));
    start.setSignature(updated);

    var json = reportCallables(process);
    var caller = json.get("elements").get(0);
    var params = caller.get("param").get("properties");
    assertThat(params.propertyNames())
        .containsExactly("user");
    assertThat(params.get("user").get("$ref").asString())
        .as("complex type trees are referenced in $defs")
        .isEqualTo("#/$defs/MyPerson");
    var person = json.get("$defs").get("MyPerson");
    assertThat(person.get("type").asString())
        .isEqualTo("object");
    assertThat(person.get("properties").propertyNames())
        .containsExactly("firstName", "lastName");
  }

  @Test
  void process_typeRefs_unresolvable() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var start = process.search().type(CallSubStart.class).findOne();
    var updated = start.getSignature()
        .setInputParameters(List.of(new VariableDesc("user", "com.acme.oblivion.Person")))
        .setOutputParameters(List.of());
    start.setSignature(updated);

    LogCollector log = new LogCollector();
    var reporter = new JsonReporter(TestComponentsMojo.testLoader(), log);
    reporter.callables(Stream.of(start));
    var json = reporter.finish();
    assertThat(json.get("elements").get(0).get("param").get("properties").get("user").get("x-java-type").asString())
        .as("type-hint for java is present; json writing succeeds even if types are partially unresolvable")
        .isEqualTo("com.acme.oblivion.Person");

    assertThat(log.getErrors()).hasSize(1);
    assertThat(log.getErrors().get(0).toString())
        .contains("Skipping schema for unresolvable type com.acme.oblivion.Person");
  }

  @Test
  void process_typeRefs_parameterized() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var start = process.search().type(CallSubStart.class).findOne();
    var updated = start.getSignature()
        .setInputParameters(
            List.of(new VariableDesc("user", "java.util.List<" + MyPerson.class.getName() + ">")))
        .setOutputParameters(List.of());
    start.setSignature(updated);

    var json = reportCallables(process);

    var userProperty = json.get("elements").get(0).get("param").get("properties").get("user");
    assertThat(userProperty.get("type").asString())
        .as("collection type is propagated to schema")
        .isEqualTo("array");
    assertThat(userProperty.get("items").get("$ref").asString())
        .as("nested type is propagated to $defs")
        .isEqualTo("#/$defs/MyPerson");

  }

  @Test
  void program_config() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var program = process.add().element(ProgramInterface.class);
    program.setJavaClass(new JavaClass(CustomProgram.class.getName()));

    var json = reportProgramJsonNode(process);
    var custom = json.get("elements").get(0);
    var config = custom.get("config");
    assertThat(config.get("javaClass").asString())
        .isEqualTo(CustomProgram.class.getName());

    assertThat(config.get("userConfig").get("type").get("$ref").asString())
        .isEqualTo("#/$defs/AgentSchema");

    var agent = json.get("$defs").get("AgentSchema");
    var props = (ObjectNode) agent.get("properties");
    assertThat(props.propertyNames())
        .containsOnly(
            "system",
            "query",

            "provider",
            "model",
            "temperature",
            "maxOutputTokens",

            "tools",
            "toolsDynamic",

            "inputGuardrails",
            "outputGuardrails",

            "resultType",
            "resultMapping");

    var system = props.get("system");
    assertThat(system.get("type").asString())
        .isEqualTo("string");
    assertThat(system.get("description").asString())
        .as("Description for properties are propagated")
        .isEqualTo("system prompt for the agent");

    var required = (ArrayNode) agent.get("required");
    assertThat(required.elements()).extracting(JsonNode::asString)
        .as("Required fields are propagated")
        .containsOnly("query");
  }

  public static class CustomProgram implements ProgramExecutor, ProgramConfigProvider {

    @Override
    public Class<?> configType() {
      return AgentSchema.class;
    }

    public static record AgentSchema(
        @JsonPropertyDescription("system prompt for the agent") String system, // macro
        @JsonProperty(required = true) @JsonPropertyDescription("user prompt for the agent") String query, // macro

        String provider, // enum (rt-eval)
        String model,
        String temperature,
        Integer maxOutputTokens,

        List<String> inputGuardrails,
        List<String> outputGuardrails,

        List<String> tools,
        String toolsDynamic, // script

        String resultMapping, // script
        String resultType // script
    ) {
    } // script) {}
  }

  @Test
  void program_without_config_provider() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var program = process.add().element(ProgramInterface.class);
    program.setJavaClass(new JavaClass(PlainProgram.class.getName()));

    var json = reportProgramJsonNode(process);
    var config = json.get("elements").get(0).get("config");
    assertThat(config.get("javaClass").asString())
        .isEqualTo(PlainProgram.class.getName());
    assertThat(config.get("userConfig"))
        .isNull();
  }

  @Test
  void process_report_appends_element_types() {
    var process = loadProcess("/base/process/myFunction.p.json", "myFunction");
    var program = process.add().element(ProgramInterface.class);
    program.setJavaClass(new JavaClass(PlainProgram.class.getName()));

    var reporter = new JsonReporter(TestComponentsMojo.testLoader(), new LogCollector());
    reporter.callables(process.search().type(CallSubStart.class).findDeep().stream());
    reporter.programs(process.search().type(ProgramInterface.class).findDeep().stream());

    assertThat(reporter.finish().get("elements"))
        .extracting(element -> element.get("type").asString())
        .containsExactly("SubProcessCall", "ProgramInterface");
  }

  @Test
  void jsf_component_schema() {
    var personType = MyPerson.class.getName();
    var component = new JsfComponent(
        "example.widgets.Chat",
        "http://ivyteam.ch/jsf/component",
        "dialog/example/widgets/Chat/Chat.xhtml",
        "Chat widget",
        List.of(
            new JsfAttribute("message", "java.lang.String", null, "Initial message", "hello", true),
            new JsfAttribute("person", personType, null, null, "#{someBean.person}", false),
            new JsfAttribute("history", personType + "[]", null, null, null, false),
            new JsfAttribute("editable", "boolean", null, null, "false", false),
            new JsfAttribute("onSend", null, "void send(java.lang.String)", null, null, false),
            new JsfAttribute("context", null, null, null, null, false)));
    var reporter = new JsonReporter(TestComponentsMojo.testLoader(), new LogCollector());

    reporter.jsfComponents(List.of(component));
    var ui = reporter.finish();
    var chat = ui.get("elements").get(0);

    assertThat(chat.get("type").asString()).isEqualTo("JsfComponent");
    assertThat(chat.get("name").asString()).isEqualTo("example.widgets.Chat");
    assertThat(chat.get("description").asString()).isEqualTo("Chat widget");
    assertThat(chat.at("/config/namespace").asString()).isEqualTo("http://ivyteam.ch/jsf/component");
    assertThat(chat.at("/config/view").asString()).isEqualTo(component.view());
    var properties = chat.at("/param/properties");
    assertThat(properties.propertyNames()).containsExactly("message", "person", "history", "editable", "onSend", "context");
    assertThat(chat.at("/param/required")).extracting(JsonNode::asString).containsExactly("message");
    assertThat(properties.at("/message/type").asString()).isEqualTo("string");
    assertThat(properties.at("/message/default").asString()).isEqualTo("hello");
    assertThat(properties.at("/message/description").asString()).isEqualTo("Initial message");
    assertThat(properties.at("/person/x-java-type").asString()).isEqualTo(personType);
    assertThat(properties.at("/person/default").asString()).isEqualTo("#{someBean.person}");
    var person = properties.at("/person/$ref").asString();
    assertThat(properties.at("/history/type").asString()).isEqualTo("array");
    assertThat(properties.at("/history/items/$ref").asString()).isEqualTo(person);
    assertThat(ui.at(person.substring(1)).get("properties").propertyNames()).containsExactly("firstName", "lastName");
    assertThat(properties.at("/editable/default").asBoolean()).isFalse();
    assertThat(properties.at("/onSend/x-jsf-method-signature").asString()).isEqualTo("void send(java.lang.String)");
    assertThat(properties.get("context").isObject()).isTrue();
    assertThat(properties.get("context")).isEmpty();
  }

  public static class PlainProgram implements ProgramExecutor {
  }

  private static JsonNode reportProgramJsonNode(Process process) {
    var reporter = new JsonReporter(TestComponentsMojo.testLoader(), new LogCollector());
    var callables = process.search().type(ProgramInterface.class).findDeep();
    reporter.programs(callables.stream());
    return reporter.finish();
  }

  

  private static JsonNode reportCallables(Process process) {
    var reporter = new JsonReporter(TestComponentsMojo.testLoader(), new LogCollector());
    var callables = process.search().type(CallSubStart.class).findDeep();
    reporter.callables(callables.stream());
    return reporter.finish();
  }

  private static Process loadProcess(String res, String name) {
    try (var in = TestJsonReporter.class.getResourceAsStream(res)) {
      return ProcessReader.readProcess(in, new ProcessName(name, ""));
    } catch (Exception ex) {
      throw new RuntimeException(ex);
    }
  }

  public static class MyPerson {
    public String firstName;
    public String lastName;
  }

}
