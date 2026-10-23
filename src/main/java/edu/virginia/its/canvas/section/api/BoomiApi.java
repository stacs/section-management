package edu.virginia.its.canvas.section.api;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonFormat.Shape;
import com.google.common.collect.Lists;
import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlist;
import edu.virginia.its.canvas.section.model.BoomiRequests.CanvasWaitlistStatus;
import edu.virginia.its.canvas.section.model.BoomiResponses.SisSection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Component
public class BoomiApi {

  private final Logger log = LoggerFactory.getLogger(BoomiApi.class);

  private final String boomiApiToken;

  private final Integer maxSectionsPerRequest;

  private final WebClient boomiApi;
  private final Duration requestTimeout;
  private final ObjectMapper objectMapper;

  @Autowired
  public BoomiApi(
      @Value("${ltitool.boomi.url}") String boomiUrl,
      @Value("${ltitool.boomi.apiTimeout:15}") Integer boomiApiTimeout,
      @Value("${ltitool.boomi.maxSectionsPerRequest:50}") Integer maxSectionsPerRequest,
      Environment environment) {
    this.maxSectionsPerRequest = maxSectionsPerRequest;
    boomiApi = WebClient.create(boomiUrl);
    requestTimeout = Duration.ofSeconds(boomiApiTimeout);
    // Boomi expects the waitlist Boolean to be a String
    objectMapper =
        JsonMapper.builder()
            .withConfigOverride(
                Boolean.class, o -> o.setFormat(JsonFormat.Value.forShape(Shape.STRING)))
            .build();
    boomiApiToken = environment.getProperty("ltitool.boomi.apiToken");
    log.info("Boomi API URL: {}", boomiUrl);
    log.info("Boomi API Timeout: {}", boomiApiTimeout);
    log.info("Boomi Max Sections Per Request: {}", maxSectionsPerRequest);
  }

  public List<SisSection> getWaitlistStatusForSections(List<CanvasWaitlistStatus> sections) {
    List<SisSection> sisSections = new ArrayList<>();
    if (!sections.isEmpty()) {
      List<List<CanvasWaitlistStatus>> sectionsList =
          Lists.partition(sections, maxSectionsPerRequest);
      for (List<CanvasWaitlistStatus> canvasWaitlistStatuses : sectionsList) {
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode waitlists = objectMapper.valueToTree(canvasWaitlistStatuses);
        body.set("classes", waitlists);
        List<SisSection> response =
            boomiApi
                .post()
                .uri("ws/rest/uvacanvas/canvasWaitlistStatus")
                .header("X-API-KEY", boomiApiToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .onStatus(
                    status -> !status.is2xxSuccessful(),
                    clientResponse ->
                        clientResponse
                            .bodyToMono(String.class)
                            .flatMap(
                                responseString -> {
                                  log.error(
                                      "Error while attempting to get canvasWaitlistStatus: {} - {}",
                                      clientResponse.statusCode(),
                                      responseString);
                                  return Mono.error(new RuntimeException("API error"));
                                }))
                .bodyToMono(JsonNode.class)
                .map(s -> s.path("waitlists"))
                .map(
                    s -> {
                      try {
                        return new ObjectMapper()
                            .convertValue(s, new TypeReference<List<SisSection>>() {});
                      } catch (JacksonException | IllegalArgumentException e) {
                        log.error("Error while deserializing waitlist sections json", e);
                        return new ArrayList<SisSection>();
                      }
                    })
                .block(requestTimeout);
        if (response != null) {
          sisSections.addAll(response);
        }
      }
    }
    return sisSections;
  }

  public void updateWaitlistsForSections(List<CanvasWaitlist> sections) {
    if (!sections.isEmpty()) {
      List<List<CanvasWaitlist>> sectionsList = Lists.partition(sections, maxSectionsPerRequest);
      for (List<CanvasWaitlist> canvasWaitlists : sectionsList) {
        ObjectNode body = objectMapper.createObjectNode();
        ArrayNode waitlists = objectMapper.valueToTree(canvasWaitlists);
        body.set("waitlists", waitlists);
        ResponseEntity<String> response =
            boomiApi
                .post()
                .uri("ws/rest/uvacanvas/canvasWaitlist")
                .header("X-API-KEY", boomiApiToken)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchangeToMono(clientResponse -> clientResponse.toEntity(String.class))
                .block(requestTimeout);
        if (response != null) {
          if (!HttpStatus.OK.equals(response.getStatusCode())) {
            log.error(
                "Received a '{}' response from server with JSON '{}' when attempting to set SIS waitlisted sections",
                response.getStatusCode(),
                response.getBody());
          }
        } else {
          log.error(
              "Received no response from server when attempting to set SIS waitlisted sections");
        }
      }
    } else {
      log.warn("Waitlist sections list to send to SIS was empty");
    }
  }
}
