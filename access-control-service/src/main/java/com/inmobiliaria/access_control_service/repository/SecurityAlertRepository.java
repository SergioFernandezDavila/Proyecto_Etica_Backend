package com.inmobiliaria.access_control_service.repository;

import com.inmobiliaria.access_control_service.domain.SecurityAlert;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SecurityAlertRepository extends MongoRepository<SecurityAlert, String> {}
