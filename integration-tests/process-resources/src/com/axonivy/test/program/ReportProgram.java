package com.axonivy.test.program;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import ch.ivyteam.ivy.process.program.activity.ProgramExecutor;
import ch.ivyteam.ivy.process.program.config.ProgramConfigProvider;

public class ReportProgram implements ProgramExecutor, ProgramConfigProvider {

  @Override
  public Class<?> configType() {
    return ReportConfig.class;
  }

  public record ReportConfig(
      @JsonProperty(required = true) @JsonPropertyDescription("reported greeting") String greeting) {
  }
}
