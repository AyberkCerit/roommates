package com.roommates.common.web;

import java.io.IOException;

/** Gövde okunurken sınır aşıldı. {@code IOException}'dır: okuyan dönüştürücü onu okuma hatası olarak taşır. */
public class RequestTooLargeException extends IOException {
    public RequestTooLargeException() {
        super("İstek gövdesi 1 MB sınırını aşıyor");
    }
}
