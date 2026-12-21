package com.sreai.shop.auth;

import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

public final class CustomerDetailsService implements UserDetailsService {

    private final CustomerAccountRepository customerAccountRepository;

    public CustomerDetailsService(CustomerAccountRepository customerAccountRepository) {
        this.customerAccountRepository = customerAccountRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        CustomerAccount account = customerAccountRepository
                .findByUsername(CustomerAccount.normalizeUsername(username))
                .orElseThrow(() -> new UsernameNotFoundException("买家账号不存在"));
        return ShopPrincipal.customer(
                account.getId(),
                account.getUsername(),
                account.getPasswordHash(),
                account.isEnabled());
    }
}
