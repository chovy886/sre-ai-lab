package com.sreai.shop.common.web;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

public record ApiErrorResponse(ErrorBody error, String requestId) {

    public record ErrorBody(
            String code,
            String message,
            @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, String> fields) {

        public ErrorBody(String code, String message) {
            this(code, message, null);
        }
    }

    public static ApiErrorResponse of(String code, String message, String requestId) {
        return new ApiErrorResponse(new ErrorBody(code, message), requestId);
    }

    public static ApiErrorResponse of(String code, String message, Map<String, String> fields, String requestId) {
        return new ApiErrorResponse(new ErrorBody(code, message, fields), requestId);
    }
}
