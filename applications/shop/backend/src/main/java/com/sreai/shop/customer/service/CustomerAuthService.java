package com.sreai.shop.customer.service;

import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerAuthService {

    private final CustomerAccountRepository customerAccountRepository;
    private final PasswordEncoder passwordEncoder;

    public CustomerAuthService(CustomerAccountRepository customerAccountRepository,
                               PasswordEncoder passwordEncoder) {
        this.customerAccountRepository = customerAccountRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public CustomerIdentity register(String rawUsername, String password) {
        String username = CustomerAccount.normalizeUsername(rawUsername);
        if (customerAccountRepository.existsByUsername(username)) {
            throw ApiException.conflict("USERNAME_EXISTS", "该用户名已被注册");
        }
        try {
            CustomerAccount saved = customerAccountRepository.saveAndFlush(
                    new CustomerAccount(username, passwordEncoder.encode(password)));
            return new CustomerIdentity(saved.getId(), saved.getUsername());
        } catch (DataIntegrityViolationException ex) {
            throw ApiException.conflict("USERNAME_EXISTS", "该用户名已被注册");
        }
    }

    public record CustomerIdentity(Long id, String username) {
    }
}
