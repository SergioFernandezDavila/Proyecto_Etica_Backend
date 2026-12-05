package com.inmobiliaria.visit_calendar_service.exception;

public class ScheduleConflictException extends RuntimeException {

  public ScheduleConflictException(String message) {
    super(message);
  }
}
