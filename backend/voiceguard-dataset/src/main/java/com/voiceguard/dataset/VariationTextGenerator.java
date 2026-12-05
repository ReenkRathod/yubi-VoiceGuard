package com.voiceguard.dataset;

@FunctionalInterface
public interface VariationTextGenerator {
  String generateVariationsJson(String prompt) throws Exception;
}
