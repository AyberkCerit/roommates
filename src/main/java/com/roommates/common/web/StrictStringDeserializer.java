package com.roommates.common.web;

import org.springframework.boot.jackson.JacksonComponent;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.jdk.StringDeserializer;

/**
 * Gövdedeki her metin alanında eşi olmayan vekil (surrogate) karakteri reddeder. Böyle bir metin UTF-8'e
 * yazılamaz: parola özetlenirken 500 verir, veritabanına ise sessizce "?" olarak gider.
 */
@JacksonComponent
public class StrictStringDeserializer extends StringDeserializer {
    @Override
    public String deserialize(JsonParser okuyucu, DeserializationContext baglam) {
        String metin = super.deserialize(okuyucu, baglam);
        // Geçerli çift tek kod noktası olarak gelir; bu aralıkta kalan yalnız eşsiz olandır.
        if (metin != null && metin.codePoints()
                .anyMatch(kod -> kod >= Character.MIN_SURROGATE && kod <= Character.MAX_SURROGATE)) {
            return baglam.reportInputMismatch(String.class, "Eşi olmayan vekil karakter");
        }
        return metin;
    }
}
