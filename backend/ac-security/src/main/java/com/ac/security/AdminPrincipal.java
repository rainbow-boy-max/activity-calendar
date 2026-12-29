package com.ac.security;

public record AdminPrincipal(String userId, String username, String role, long tokenVersion) {}
