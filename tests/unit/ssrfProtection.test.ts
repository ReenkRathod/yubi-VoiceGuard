import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { assertSafeOutboundUrl } from "../../apps/api/src/adapters/httpAgentAdapter.js";

describe("SSRF protection for outbound HTTP target-agent adapter", () => {
  it("blocks localhost, loopback, private RFC1918, cloud metadata, and non-HTTPS URLs", async () => {
    const blockedUrls = [
      "http://example.com/agent",
      "https://localhost:4000/agent",
      "https://127.0.0.1/agent",
      "https://169.254.169.254/latest/meta-data/",
      "https://10.0.0.5/internal",
      "https://172.16.10.2/internal",
      "https://192.168.1.1/admin",
      "https://[::1]/agent",
      "https://metadata.google.internal/computeMetadata/v1/",
      "file:///etc/passwd"
    ];

    for (const url of blockedUrls) {
      await assert.rejects(() => assertSafeOutboundUrl(url));
    }
  });

  it("allows valid public HTTPS IP literal URLs", async () => {
    const safe = await assertSafeOutboundUrl("https://93.184.216.34/v1/agent");
    assert.equal(safe.protocol, "https:");
    assert.equal(safe.hostname, "93.184.216.34");
  });
});
