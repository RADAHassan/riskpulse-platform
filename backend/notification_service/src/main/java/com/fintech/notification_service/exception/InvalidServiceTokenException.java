package com.fintech.notification_service.exception;

public class InvalidServiceTokenException extends RuntimeException {
    public InvalidServiceTokenException() {
        super("Jeton de service absent ou invalide");
    }
}