package com.sreai.shop.customer.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.customer.service.CustomerAddressService;
import com.sreai.shop.customer.web.CustomerDtos.AddressRequest;
import com.sreai.shop.customer.web.CustomerDtos.AddressResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/customer/addresses")
public class CustomerAddressController {

    private final CustomerAddressService customerAddressService;

    public CustomerAddressController(CustomerAddressService customerAddressService) {
        this.customerAddressService = customerAddressService;
    }

    @GetMapping
    public List<AddressResponse> list(@AuthenticationPrincipal ShopPrincipal principal) {
        return customerAddressService.list(customerId(principal));
    }

    @GetMapping("/{id}")
    public AddressResponse get(@AuthenticationPrincipal ShopPrincipal principal, @PathVariable Long id) {
        return customerAddressService.get(customerId(principal), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddressResponse create(@AuthenticationPrincipal ShopPrincipal principal,
                                  @Valid @RequestBody AddressRequest request) {
        return customerAddressService.create(customerId(principal), request);
    }

    @PutMapping("/{id}")
    public AddressResponse update(@AuthenticationPrincipal ShopPrincipal principal, @PathVariable Long id,
                                  @Valid @RequestBody AddressRequest request) {
        return customerAddressService.update(customerId(principal), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal ShopPrincipal principal, @PathVariable Long id) {
        customerAddressService.delete(customerId(principal), id);
    }

    private Long customerId(ShopPrincipal principal) {
        return Long.valueOf(principal.id());
    }
}
