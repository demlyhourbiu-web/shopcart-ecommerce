package com.example.myproject.twd.service;

import java.util.Map;

public record PaymentStart(String reference, String redirectUrl, String formAction, Map<String, String> formFields) {
}
