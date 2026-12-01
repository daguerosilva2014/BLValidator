package com.blvalidator.carrier;

import java.util.List;
import java.util.UUID;

import com.blvalidator.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/carriers")
public class CarrierController {
    private final CarrierService carriers;
    private final CurrentUser currentUser;

    public CarrierController(CarrierService carriers, CurrentUser currentUser) {
        this.carriers = carriers;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<CarrierResponse> list() {
        return carriers.list(currentUser.clientId()).stream().map(CarrierResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public CarrierResponse create(@RequestBody CarrierRequest request) {
        return CarrierResponse.from(carriers.create(currentUser.clientId(), request.templateId(),
                request.name(), request.prefix()));
    }

    @PutMapping("/{carrierId}")
    @PreAuthorize("hasRole('ADMIN')")
    public CarrierResponse update(@PathVariable UUID carrierId, @RequestBody CarrierRequest request) {
        return CarrierResponse.from(carriers.update(currentUser.clientId(), carrierId, request.templateId(),
                request.name(), request.prefix()));
    }

    public record CarrierRequest(String name, String prefix, UUID templateId) {
    }

    public record CarrierResponse(UUID id, String name, String prefix, UUID templateId) {
        static CarrierResponse from(Carrier carrier) {
            return new CarrierResponse(carrier.getId(), carrier.getName(), carrier.getPrefix(),
                    carrier.getTemplate().getId());
        }
    }
}
