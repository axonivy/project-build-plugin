package ch.ivyteam.ivy.maven.report;

import static ch.ivyteam.ivy.ProjectDir.DIALOG;
import static ch.ivyteam.ivy.ProjectDir.WEB_CONTENT;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.maven.plugin.logging.Log;
import org.codehaus.plexus.util.DirectoryScanner;

class JsfComponentReader {

  private static final String XHTML = ".xhtml";
  private static final Path RESOURCES = Path.of(WEB_CONTENT, "resources");
  private static final String JSF_COMPOSITE = "jakarta.faces.composite";
  private static final String IVY_COMPONENT = "http://ivyteam.ch/jsf/component";
  private static final Set<String> COMPOSITE_NAMESPACES = Set.of(
      JSF_COMPOSITE, "http://xmlns.jcp.org/jsf/composite", "http://java.sun.com/jsf/composite");

  private final Path projectDir;
  private final Log log;
  private final XMLInputFactory xml = XMLInputFactory.newDefaultFactory();

  JsfComponentReader(Path projectDir, Log log) {
    this.projectDir = projectDir;
    this.log = log;
    xml.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    xml.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
  }

  List<JsfComponent> components() throws IOException {
    var components = new ArrayList<JsfComponent>();
    for (var view : componentViews()) {
      component(view).ifPresent(components::add);
    }
    return components;
  }

  List<Path> componentViews() {
    var scanner = new DirectoryScanner();
    scanner.setBasedir(projectDir.toFile());
    scanner.setIncludes(new String[] {DIALOG + "/**/*" + XHTML, resourcePath(RESOURCES) + "/*/*" + XHTML});
    scanner.setFollowSymlinks(false);
    scanner.scan();

    return Arrays.stream(scanner.getIncludedFiles()).map(Path::of).sorted().filter(this::hasComponentPath).toList();
  }

  Optional<JsfComponent> component(Path view) throws IOException {
    var ivy = view.startsWith(DIALOG);
    var name = view.getFileName().toString();
    name = name.substring(0, name.length() - XHTML.length());
    var folder = view.getParent();
    var tag = ivy ? resourcePath(Path.of(DIALOG).relativize(folder)).replace('/', '.') : name;
    var namespace = ivy ? IVY_COMPONENT : JSF_COMPOSITE + "/" + folder.getFileName();

    try (var input = Files.newInputStream(projectDir.resolve(view))) {
      var reader = xml.createXMLStreamReader(input);
      try {
        while (reader.hasNext()) {
          if (reader.next() == XMLStreamConstants.START_ELEMENT && isComposite(reader, "interface")) {
            if (!ivy || "IvyComponent".equals(reader.getAttributeValue(null, "componentType"))) {
              var description = reader.getAttributeValue(null, "shortDescription");
              return Optional.of(new JsfComponent(tag, namespace, resourcePath(view), description, attributes(reader, view)));
            }
            return Optional.empty();
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException ex) {
      log.warn("Skipping JSF component metadata in " + view + ": " + ex.getMessage());
    }
    return Optional.empty();
  }

  private boolean hasComponentPath(Path view) {
    if (!view.startsWith(DIALOG)) {
      return true;
    }
    var name = view.getFileName().toString();
    name = name.substring(0, name.length() - XHTML.length());
    var folder = view.getParent();
    return folder.getNameCount() >= 2 && name.equals(folder.getFileName().toString());
  }

  private List<JsfAttribute> attributes(XMLStreamReader reader, Path view) throws XMLStreamException {
    var attributes = new ArrayList<JsfAttribute>();
    int depth = 1;
    while (depth > 0) {
      switch (reader.next()) {
        case XMLStreamConstants.START_ELEMENT -> {
          if (depth++ == 1 && isComposite(reader, "attribute")) {
            var name = reader.getAttributeValue(null, "name");
            if (name == null || name.isBlank()) {
              log.warn("Skipping unnamed JSF component attribute in " + view + ":" + reader.getLocation().getLineNumber());
              continue;
            }
            attributes.add(new JsfAttribute(name, reader.getAttributeValue(null, "type"),
                reader.getAttributeValue(null, "method-signature"), reader.getAttributeValue(null, "shortDescription"),
                reader.getAttributeValue(null, "default"),
                Boolean.parseBoolean(reader.getAttributeValue(null, "required"))));
          }
        }
        case XMLStreamConstants.END_ELEMENT -> depth--;
      }
    }
    return attributes;
  }

  private static boolean isComposite(XMLStreamReader reader, String name) {
    var namespace = reader.getNamespaceURI();
    return name.equals(reader.getLocalName()) && namespace != null && COMPOSITE_NAMESPACES.contains(namespace);
  }

  private static String resourcePath(Path path) {
    return path.toString().replace('\\', '/');
  }

  record JsfComponent(String name, String namespace, String view, String description, List<JsfAttribute> attributes) {
  }

  record JsfAttribute(String name, String type, String methodSignature, String description, String defaultValue,
      boolean required) {
  }
}
