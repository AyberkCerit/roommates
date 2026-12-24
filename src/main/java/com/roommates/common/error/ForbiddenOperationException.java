package com.roommates.common.error;

public class ForbiddenOperationException extends RuntimeException {
    public ForbiddenOperationException(String mesaj) {
        super(mesaj);
    }
}
