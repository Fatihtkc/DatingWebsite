package com.datingapp.backend.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** An answer the client acts on by its code; the message is written for the person. */
@Getter
public class CodedException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public CodedException(HttpStatus status, String code, String message){
        super(message);
        this.status = status;
        this.code = code;
    }
}
