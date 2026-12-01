package ch.ivyteam.ivy.maven.report;

import java.lang.reflect.Constructor;
import java.lang.reflect.Type;
import java.util.Optional;

import org.apache.maven.plugin.logging.Log;

import ch.ivyteam.ivy.process.program.config.ProgramConfigProvider;

/**
 * Loads program instances and retrieves their configuration types.
 * Work-around with reflection; due to classloader constraints.
 */
class ProgramLoader {

  private final Log log;

  ProgramLoader(Log log) {
    this.log = log;
  }

  Optional<Type> programConfigType(Object program) {
    var providerInterface = findInterface(program.getClass(), ProgramConfigProvider.class.getName());
    if (providerInterface.isEmpty()) {
      return Optional.empty();
    }
    try {
      Object configType = providerInterface.get().getMethod("configType").invoke(program);
      if (configType instanceof Type type) {
        return Optional.of(type);
      }
      log.error("Failed to read program config type from " + program.getClass()
          + ": configType() did not return a type");
    } catch (ReflectiveOperationException ex) {
      log.error("Failed to read program config type from " + program.getClass(), ex);
    }
    return Optional.empty();
  }

  private static Optional<Class<?>> findInterface(Class<?> type, String interfaceName) {
    if (type == null) {
      return Optional.empty();
    }
    for (Class<?> implementedInterface : type.getInterfaces()) {
      if (interfaceName.equals(implementedInterface.getName())) {
        return Optional.of(implementedInterface);
      }
      var inherited = findInterface(implementedInterface, interfaceName);
      if (inherited.isPresent()) {
        return inherited;
      }
    }
    return findInterface(type.getSuperclass(), interfaceName);
  }

  Object programInstance(Type programType) {
    try {
      Constructor<?>[] declaredConstructors = ((Class<?>) programType).getDeclaredConstructors();
      return declaredConstructors[0].newInstance();
    } catch (Throwable ex) {
      log.error("Failed to instantiate program executor "+programType, ex);
      return null;
    }
  }
}