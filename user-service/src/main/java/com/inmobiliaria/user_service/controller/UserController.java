package com.inmobiliaria.user_service.controller;

import com.inmobiliaria.user_service.client.IdentityClient;
import com.inmobiliaria.user_service.dto.request.CreateUserRequest;
import com.inmobiliaria.user_service.dto.response.ApiResponse;
import com.inmobiliaria.user_service.dto.response.ResponseFactory;
import com.inmobiliaria.user_service.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
@RequiredArgsConstructor
public class UserController {

  private final UserService userService;
  private final ResponseFactory responseFactory;

  @PostMapping
  @PreAuthorize("@perm.has('users', 'create')")
  public ResponseEntity<ApiResponse<IdentityClient.UserResponse>> create(
      @RequestBody @Valid CreateUserRequest request) {
    IdentityClient.UserResponse data = userService.create(request);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(responseFactory.created("User created successfully", data));
  }
}
