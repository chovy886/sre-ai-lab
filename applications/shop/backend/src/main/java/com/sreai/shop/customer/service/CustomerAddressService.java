package com.sreai.shop.customer.service;

import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.domain.CustomerAddress;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import com.sreai.shop.customer.repository.CustomerAddressRepository;
import com.sreai.shop.customer.web.CustomerDtos.AddressRequest;
import com.sreai.shop.customer.web.CustomerDtos.AddressResponse;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class CustomerAddressService {

    private static final long MAX_ADDRESSES_PER_CUSTOMER = 20;

    private final CustomerAccountRepository customerAccountRepository;
    private final CustomerAddressRepository customerAddressRepository;

    public CustomerAddressService(CustomerAccountRepository customerAccountRepository,
                                  CustomerAddressRepository customerAddressRepository) {
        this.customerAccountRepository = customerAccountRepository;
        this.customerAddressRepository = customerAddressRepository;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(Long customerId) {
        return customerAddressRepository.findAllByCustomerIdOrderByIdDesc(customerId).stream()
                .map(CustomerAddressService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public AddressResponse get(Long customerId, Long addressId) {
        return toResponse(loadOwned(customerId, addressId));
    }

    @Transactional
    public AddressResponse create(Long customerId, AddressRequest request) {
        if (customerAddressRepository.countByCustomerId(customerId) >= MAX_ADDRESSES_PER_CUSTOMER) {
            throw ApiException.conflict("ADDRESS_LIMIT_REACHED", "最多保存 " + MAX_ADDRESSES_PER_CUSTOMER + " 个收货地址");
        }
        CustomerAccount customer = customerAccountRepository.findById(customerId)
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "买家账号不存在"));
        CustomerAddress address = new CustomerAddress(
                customer,
                request.recipientName().trim(),
                request.phone().trim(),
                request.province().trim(),
                request.city().trim(),
                request.district().trim(),
                request.detailAddress().trim());
        return toResponse(customerAddressRepository.saveAndFlush(address));
    }

    @Transactional
    public AddressResponse update(Long customerId, Long addressId, AddressRequest request) {
        if (request.version() == null) {
            throw ApiException.badRequest("ADDRESS_VERSION_REQUIRED", "修改地址时必须携带版本号");
        }
        CustomerAddress address = loadOwned(customerId, addressId);
        if (address.getVersion() != request.version()) {
            throw addressVersionConflict();
        }
        address.update(
                request.recipientName().trim(),
                request.phone().trim(),
                request.province().trim(),
                request.city().trim(),
                request.district().trim(),
                request.detailAddress().trim());
        try {
            return toResponse(customerAddressRepository.saveAndFlush(address));
        } catch (ObjectOptimisticLockingFailureException ex) {
            throw addressVersionConflict();
        }
    }

    @Transactional
    public void delete(Long customerId, Long addressId) {
        customerAddressRepository.delete(loadOwned(customerId, addressId));
        customerAddressRepository.flush();
    }

    private CustomerAddress loadOwned(Long customerId, Long addressId) {
        return customerAddressRepository.findByIdAndCustomerId(addressId, customerId)
                .orElseThrow(() -> ApiException.notFound("ADDRESS_NOT_FOUND", "收货地址不存在: " + addressId));
    }

    private ApiException addressVersionConflict() {
        return ApiException.conflict("ADDRESS_VERSION_CONFLICT", "地址已被修改，请刷新后重试");
    }

    public static AddressResponse toResponse(CustomerAddress address) {
        return new AddressResponse(
                address.getId(),
                address.getRecipientName(),
                address.getPhone(),
                address.getProvince(),
                address.getCity(),
                address.getDistrict(),
                address.getDetailAddress(),
                address.getVersion(),
                toInstant(address.getCreatedAt()),
                toInstant(address.getUpdatedAt()));
    }

    private static Instant toInstant(java.time.LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
