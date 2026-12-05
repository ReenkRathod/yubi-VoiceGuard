package com.voiceguard.api.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class WebSpaFallbackController {

  @GetMapping(value = {"/", "/agents", "/datasets", "/runs", "/violations", "/benchmarks"})
  public String forwardSpa() {
    return "forward:/index.html";
  }
}
