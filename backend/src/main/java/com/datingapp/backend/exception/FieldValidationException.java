package com.datingapp.backend.exception;

/**
 * A rule about one request field that only the service can check (for example a date of birth that may not
 * change). Mapped to 400 VALIDATION_FAILED with {@code fieldErrors[field] = message}, exactly like a failed
 * {@code @Valid}, so forms show it next to the field.
 */
public class FieldValidationException extends RuntimeException{

    private final String field;

    public FieldValidationException(String field, String message){
        super(message);
        this.field = field;
    }

    public String getField(){
        return field;
    }
}
