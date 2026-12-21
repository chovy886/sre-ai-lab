package com.sreai.shop.customer.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class CustomerDtos {

    private CustomerDtos() {
    }

    public record CustomerRegisterRequest(
            @NotBlank(message = "用户名不能为空")
            @Size(max = 80, message = "用户名不超过 80 个字符")
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._-]{2,39}", message = "用户名需为 3～40 位字母、数字、点、下划线或连字符")
            String username,
            @NotBlank(message = "密码不能为空")
            @Size(min = 8, max = 72, message = "密码长度需为 8～72 个字符")
            String password) {
    }

    public record CustomerLoginRequest(
            @NotBlank(message = "用户名不能为空") @Size(max = 80) String username,
            @NotBlank(message = "密码不能为空") @Size(max = 200) String password) {
    }

    public record CustomerSessionResponse(String id, String username, String domain, boolean authenticated) {
    }

    public record AddressRequest(
            @NotBlank(message = "收件人不能为空") @Size(max = 60, message = "收件人不超过 60 个字符") String recipientName,
            @NotBlank(message = "联系方式不能为空")
            @Pattern(regexp = "[0-9+() -]{6,30}", message = "联系方式格式不正确")
            String phone,
            @NotBlank(message = "省份不能为空") @Size(max = 60, message = "省份不超过 60 个字符") String province,
            @NotBlank(message = "城市不能为空") @Size(max = 60, message = "城市不超过 60 个字符") String city,
            @NotBlank(message = "区县不能为空") @Size(max = 60, message = "区县不超过 60 个字符") String district,
            @NotBlank(message = "详细地址不能为空")
            @Size(max = 240, message = "详细地址不超过 240 个字符")
            String detailAddress,
            Long version) {
    }

    public record AddressResponse(
            Long id,
            String recipientName,
            String phone,
            String province,
            String city,
            String district,
            String detailAddress,
            long version,
            Instant createdAt,
            Instant updatedAt) {
    }
}
