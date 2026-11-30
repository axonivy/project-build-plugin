package ch.ivyteam.ivy.maven.report;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.apache.maven.plugin.logging.Log;

import com.github.victools.jsonschema.generator.Option;
import com.github.victools.jsonschema.generator.OptionPreset;
import com.github.victools.jsonschema.generator.SchemaBuilder;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import com.github.victools.jsonschema.generator.SchemaGeneratorConfigBuilder;
import com.github.victools.jsonschema.generator.SchemaVersion;
import com.github.victools.jsonschema.module.jackson.JacksonOption;
import com.github.victools.jsonschema.module.jackson.JacksonSchemaModule;

import ch.ivyteam.ivy.maven.report.JsfComponentReader.JsfAttribute;
import ch.ivyteam.ivy.maven.report.JsfComponentReader.JsfComponent;
import ch.ivyteam.ivy.process.model.NodeElement;
import ch.ivyteam.ivy.process.model.element.Tagable;
import ch.ivyteam.ivy.process.model.element.activity.ProgramInterface;
import ch.ivyteam.ivy.process.model.element.activity.SubProcessCall;
import ch.ivyteam.ivy.process.model.element.activity.value.ProcessCallSignature;
import ch.ivyteam.ivy.process.model.element.event.start.CallSubStart;
import ch.ivyteam.ivy.process.model.element.event.start.value.CallSignature;
import ch.ivyteam.ivy.process.model.value.scripting.VariableDesc;
import ch.ivyteam.ivy.process.schema.adapter.call.ProcessRefAdapter;
import ch.ivyteam.ivy.scripting.types.loader.QualifiedTypeLoader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

public class JsonReporter {

  private final Function<String, Type> typeLoader;
  private final SchemaBuilder schemaGenerator;
  private final ObjectNode components;
  private final ArrayNode elements;
  private final Log log;

  public JsonReporter(Function<String, Type> typeLoader, Log log) {
    this.typeLoader = typeLoader;
    this.log = log;
    this.schemaGenerator = schemaGenerator();
    this.components = JsonNodeFactory.instance.objectNode();
    this.elements = components.putArray("elements");
  }

  public void callables(Stream<CallSubStart> callables) {
    callables.forEach(callable -> elements.add(reportJson(callable)));
  }

  private ObjectNode reportJson(CallSubStart callable) {
    var element = element(callable, SubProcessCall.class.getSimpleName());

    CallSignature signature = callable.getSignature();
    var config = element.putObject("config");
    var ref = new ProcessCallSignature(callable.getRootProcess().getFullQualifiedName(), signature.toReference());
    config.put("processCall", new ProcessRefAdapter().toSchema(ref));
    var ins = signature.getInputParameters();
    if (!ins.isEmpty()) {
      element.set("param", schemaOf(ins));
    }
    var outs = signature.getOutputParameters();
    if (!outs.isEmpty()) {
      element.set("result", schemaOf(outs));
    }
    return element;
  }

  private static ObjectNode element(NodeElement node, String type) {
    var element = JsonNodeFactory.instance.objectNode();
    element.put("type", type);
    optional(node.getName())
        .ifPresent(name -> element.put("name", name));
    optional(node.getDescription())
        .ifPresent(description -> element.put("description", description));
    node.getShape().getCustomSymbol()
        .ifPresent(symbol -> element.put("icon", symbol.toASCIIString()));
    if (node instanceof Tagable tagable) {
      var tags = tagable.getTags().toList();
      if (!tags.isEmpty()) {
        var tagsArray = element.putArray("tags");
        tags.forEach(tagsArray::add);
      }
    }
    return element;
  }

  private static Optional<String> optional(String name) {
    return Optional.ofNullable(name)
        .filter(Predicate.not(String::isBlank));
  }

  private JsonNode schemaOf(List<VariableDesc> variables) {
    var schema = object();

    var props = schema.putObject("properties");
    for (var variable : variables) {

      var fullType = variable.getType().fullQualifiedName();
      var varSchema = load(fullType)
          .map(this::typeRef)
          .orElseGet(JsonReporter::object);
      props.set(variable.getName(), varSchema);

      var info = variable.getInfo();
      optional(info.getDescription())
          .ifPresent(description -> varSchema.put("description", description));

      if (varSchema.get("type") instanceof StringNode jsonType && "object".equals(jsonType.stringValue())) {
        varSchema.put("x-java-type", variable.getType().getName());
      }
    }
    return schema;
  }

  private ObjectNode typeRef(Type type) {
    try {
      return schemaGenerator.createSchemaReference(type);
    } catch (Throwable ex) {
      log.error("Skipping schema for unresolvable type " + type, ex);
      return JsonReporter.object();
    }
  }

  public JsonNode finish() {
    var defs = schemaGenerator.collectDefinitions("$defs");
    if (!defs.isEmpty()) {
      components.set("$defs", defs);
    }
    return components;
  }

  private static SchemaBuilder schemaGenerator() {
    var config = new SchemaGeneratorConfigBuilder(SchemaVersion.DRAFT_2019_09, OptionPreset.PLAIN_JSON)
        .with(new JacksonSchemaModule(JacksonOption.RESPECT_JSONPROPERTY_REQUIRED))
        .with(Option.DEFINITIONS_FOR_ALL_OBJECTS)
        .with(Option.GETTER_METHODS)
        .with(Option.FIELDS_DERIVED_FROM_ARGUMENTFREE_METHODS)
        .build();
    return new SchemaGenerator(config).buildMultipleSchemaDefinitions();
  }

  private Optional<Type> load(String fullType) {
    try {
      var type = QualifiedTypeLoader.of(typeLoader).load(fullType);
      return Optional.of(type);
    } catch (Throwable ex) {
      log.error("Skipping schema for unresolvable type " + fullType, ex);
      return Optional.empty();
    }
  }

  private static ObjectNode object() {
    return JsonNodeFactory.instance.objectNode().put("type", "object");
  }

  public void programs(Stream<ProgramInterface> programs) {
    programs.forEach(program -> elements.add(reportJson(program)));
  }

  private JsonNode reportJson(ProgramInterface program) {
    var element = element(program, ProgramInterface.class.getSimpleName());

    var config = element.putObject("config");
    config.put("javaClass", program.getJavaClass().className());
    var configType = load(program.getJavaClass().className())
        .map(new ProgramLoader(log)::programInstance)
        .flatMap(new ProgramLoader(log)::programConfigType);
    configType.ifPresent(type -> config.putObject("userConfig").set("type", typeRef(type)));
    return element;
  }

  void jsfComponents(List<JsfComponent> views) {
    for (var view : views) {
      var element = elements.addObject();
      element.put("type", "JsfComponent");
      element.put("name", view.name());
      optional(view.description()).ifPresent(description -> element.put("description", description));
      var config = element.putObject("config");
      config.put("namespace", view.namespace());
      config.put("view", view.view());
      if (!view.attributes().isEmpty()) {
        var param = object();
        var props = param.putObject("properties");
        for (var attribute : view.attributes()) {
          props.set(attribute.name(), jsfAttribute(attribute));
          if (attribute.required()) {
            param.withArray("required").add(attribute.name());
          }
        }
        element.set("param", param);
      }
    }
  }

  private ObjectNode jsfAttribute(JsfAttribute attribute) {
    var type = optional(attribute.type()).map(String::strip);
    var schema = type.map(this::jsfTypeSchema).orElseGet(JsonNodeFactory.instance::objectNode);
    type.ifPresentOrElse(
        name -> schema.put("x-java-type", name),
        () -> optional(attribute.methodSignature()).ifPresent(signature -> schema.put("x-jsf-method-signature", signature)));
    optional(attribute.description()).ifPresent(description -> schema.put("description", description));
    optional(attribute.defaultValue()).ifPresent(value -> addDefault(schema, value));
    return schema;
  }

  private static void addDefault(ObjectNode schema, String value) {
    if (value.startsWith("#{") && value.endsWith("}")) {
      schema.put("default", value);
      return;
    }
    switch (schema.path("type").asString("")) {
      case "boolean" -> {
        if ("true".equals(value) || "false".equals(value)) {
          schema.put("default", Boolean.parseBoolean(value));
        } else {
          schema.put("default", value);
        }
      }
      case "integer" -> addNumericDefault(schema, value, true);
      case "number" -> addNumericDefault(schema, value, false);
      default -> schema.put("default", value);
    }
  }

  private static void addNumericDefault(ObjectNode schema, String value, boolean integer) {
    try {
      var number = new BigDecimal(value);
      if (integer) {
        schema.put("default", number.longValueExact());
      } else {
        schema.put("default", number.doubleValue());
      }
    } catch (NumberFormatException | ArithmeticException ex) {
      schema.put("default", value);
    }
  }

  private ObjectNode jsfTypeSchema(String name) {
    if (name.endsWith("[]")) {
      var schema = JsonNodeFactory.instance.objectNode().put("type", "array");
      schema.set("items", jsfTypeSchema(name.substring(0, name.length() - 2).stripTrailing()));
      return schema;
    }
    var primitive = Class.forPrimitiveName(name);
    return primitive == null
        ? load(name).map(this::typeRef).orElseGet(JsonNodeFactory.instance::objectNode)
        : typeRef(primitive);
  }
}
