package ch.ivyteam.ivy.maven.report;

import java.lang.reflect.Type;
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

}
