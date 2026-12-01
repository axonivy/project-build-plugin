package ch.ivyteam.ivy.maven.report;

import java.lang.reflect.Constructor;
import java.lang.reflect.Type;
import java.util.Optional;

import org.apache.maven.plugin.logging.Log;

import ch.ivyteam.ivy.process.program.config.ProgramConfigProvider;

/**
 * Loads program instances and retrieves their configuration types.
 */
class ProgramLoader {

  private final Log log;

  ProgramLoader(Log log) {
    this.log = log;
  }

  Optional<Type> programConfigType(Object program) {
    if (program instanceof ProgramConfigProvider provider) {
      return Optional.of(provider.configType());
    }
    log.warn("Not a config provider "+program);
    return Optional.empty();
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