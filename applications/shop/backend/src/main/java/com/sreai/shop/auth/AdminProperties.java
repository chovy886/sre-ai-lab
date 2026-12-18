package com.sreai.shop.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "shop.admin")
public record AdminProperties(String username, String password) {
}
