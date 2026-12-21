package com.sreai.shop.customer.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.customer.service.CustomerAuthService;
import com.sreai.shop.customer.web.CustomerDtos.CustomerLoginRequest;
import com.sreai.shop.customer.web.CustomerDtos.CustomerRegisterRequest;
import com.sreai.shop.customer.web.CustomerDtos.CustomerSessionResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/customer/auth")
public class CustomerAuthController {

    private final CustomerAuthService customerAuthService;
    private final AuthenticationManager customerAuthenticationManager;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

    public CustomerAuthController(
            CustomerAuthService customerAuthService,
            @Qualifier("customerAuthenticationManager") AuthenticationManager customerAuthenticationManager,
            SecurityContextRepository securityContextRepository) {
        this.customerAuthService = customerAuthService;
        this.customerAuthenticationManager = customerAuthenticationManager;
        this.securityContextRepository = securityContextRepository;
    }

    public record CsrfResponse(String cookieName, String headerName) {
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken csrfToken) {
        csrfToken.getToken();
        return new CsrfResponse("XSRF-TOKEN", csrfToken.getHeaderName());
    }

    @PostMapping("/register")
    public CustomerSessionResponse register(@Valid @RequestBody CustomerRegisterRequest body,
                                            HttpServletRequest request, HttpServletResponse response) {
        CustomerAuthService.CustomerIdentity identity = customerAuthService.register(body.username(), body.password());
        return establishSession(identity.username(), body.password(), request, response);
    }

    @PostMapping("/login")
    public CustomerSessionResponse login(@Valid @RequestBody CustomerLoginRequest body,
                                         HttpServletRequest request, HttpServletResponse response) {
        return establishSession(body.username(), body.password(), request, response);
    }

    @GetMapping("/me")
    public CustomerSessionResponse me(Authentication authentication) {
        ShopPrincipal principal = (ShopPrincipal) authentication.getPrincipal();
        return new CustomerSessionResponse(principal.id(), principal.username(), principal.domain().name(), true);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        logoutHandler.logout(request, response, authentication);
        return Map.of("authenticated", false);
    }

    private CustomerSessionResponse establishSession(String username, String password,
                                                     HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = customerAuthenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(username, password));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        } else {
            request.getSession(true);
        }
        securityContextRepository.saveContext(context, request, response);
        ShopPrincipal principal = (ShopPrincipal) authentication.getPrincipal();
        return new CustomerSessionResponse(principal.id(), principal.username(), principal.domain().name(), true);
    }
}
