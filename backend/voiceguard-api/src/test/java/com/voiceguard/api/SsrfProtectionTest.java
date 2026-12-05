package com.voiceguard.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.voiceguard.api.adapters.HttpAgentAdapter;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class SsrfProtectionTest {

  @Test
  void blocksLocalhostLoopbackPrivateAndNonHttpsUrls() {
    List<String> blockedUrls =
        List.of(
            "http://example.com/agent",
            "https://localhost:4000/agent",
            "https://127.0.0.1/agent",
            "https://169.254.169.254/latest/meta-data/",
            "https://10.0.0.5/internal",
            "https://172.16.10.2/internal",
            "https://192.168.1.1/admin",
            "https://[::1]/agent",
            "https://metadata.google.internal/computeMetadata/v1/",
            "file:///etc/passwd");

    for (String url : blockedUrls) {
      assertThrows(Exception.class, () -> HttpAgentAdapter.assertSafeOutboundUrl(url), url);
    }
  }

  @Test
  void allowsValidPublicHttpsIpLiteralUrls() throws Exception {
    URI safe = HttpAgentAdapter.assertSafeOutboundUrl("https://93.184.216.34/v1/agent");
    assertEquals("https", safe.getScheme());
    assertEquals("93.184.216.34", safe.getHost());
  }
}
