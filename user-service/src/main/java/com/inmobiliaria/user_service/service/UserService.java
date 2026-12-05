package com.inmobiliaria.user_service.service;

import com.inmobiliaria.user_service.client.IdentityClient;
import com.inmobiliaria.user_service.dto.request.CreateUserRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserService {

  private final IdentityClient identityClient;

  public IdentityClient.UserResponse create(CreateUserRequest request) {
    return identityClient.createUser(request);
  }
}
