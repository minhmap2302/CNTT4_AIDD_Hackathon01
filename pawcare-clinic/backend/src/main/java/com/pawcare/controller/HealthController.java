package com.pawcare.controller;

import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class HealthController {
  private final String configuredToday;

  public HealthController(@Value("${pawcare.today:2026-12-20}") String configuredToday) {
    this.configuredToday = configuredToday;
  }

  @GetMapping("/health")
  public Map<String, Object> health() {
    return Map.of("ok", true, "today", configuredToday);
  }
}