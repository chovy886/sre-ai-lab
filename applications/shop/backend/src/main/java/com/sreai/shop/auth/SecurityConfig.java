package com.sreai.shop.auth;

import com.sreai.shop.common.web.SecurityErrorWriter;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.util.StringUtils;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import org.springframework.beans.factory.annotation.Qualifier;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean("adminUserDetailsService")
    UserDetailsService adminUserDetailsService(AdminProperties properties, PasswordEncoder encoder) {
        if (!StringUtils.hasText(properties.username())) {
            throw new IllegalStateException("必须设置 SHOP_ADMIN_USERNAME");
        }
        if (!StringUtils.hasText(properties.password()) || properties.password().length() < 8) {
            throw new IllegalStateException("必须设置 SHOP_ADMIN_PASSWORD，且长度不少于 8 个字符");
        }
        String username = properties.username();
        UserDetails admin = ShopPrincipal.admin(username, encoder.encode(properties.password()));
        return candidate -> {
            if (!username.equals(candidate)) {
                throw new org.springframework.security.core.userdetails.UsernameNotFoundException("管理员不存在");
            }
            return admin;
        };
    }

    @Bean("adminAuthenticationManager")
    AuthenticationManager adminAuthenticationManager(
            @Qualifier("adminUserDetailsService") UserDetailsService userDetailsService,
            PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean("customerAuthenticationManager")
    AuthenticationManager customerAuthenticationManager(CustomerAccountRepository customerAccountRepository,
                                                        PasswordEncoder encoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(
                new CustomerDetailsService(customerAccountRepository));
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SecurityErrorWriter errors,
                                    SecurityContextRepository securityContextRepository) throws Exception {
        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/api/admin/auth/csrf",
                                "/api/admin/auth/login",
                                "/api/admin/auth/logout",
                                "/api/customer/auth/csrf",
                                "/api/customer/auth/register",
                                "/api/customer/auth/login",
                                "/api/customer/auth/logout",
                                "/api/store/**",
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/customer/**").hasRole("CUSTOMER")
                        .anyRequest().denyAll())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, ex) ->
                                errors.write(request, response, HttpStatus.UNAUTHORIZED,
                                        "UNAUTHENTICATED", "未登录或会话已过期"))
                        .accessDeniedHandler((request, response, ex) ->
                                errors.write(request, response, HttpStatus.FORBIDDEN,
                                        "FORBIDDEN", "没有访问权限或请求令牌无效")))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions(frame -> frame.deny()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED));
        return http.build();
    }
}
