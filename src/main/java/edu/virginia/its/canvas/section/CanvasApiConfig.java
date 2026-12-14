package edu.virginia.its.canvas.section;

import edu.virginia.lts.canvas.config.CanvasWebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

@Configuration
public class CanvasApiConfig {

  @Bean
  CanvasWebClientCustomizer canvasUserAgent() {
    return builder -> builder.defaultHeader(HttpHeaders.USER_AGENT, userAgent());
  }

  public static String userAgent() {
    String toolName = CanvasApiConfig.class.getPackage().getImplementationTitle();
    String toolVersion = CanvasApiConfig.class.getPackage().getImplementationVersion();
    return toolName + ":" + toolVersion;
  }
}
