package com.inmobiliaria.identity_service.config;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.inmobiliaria.identity_service.dto.response.ApiResponse;
import feign.Response;
import feign.Util;
import feign.codec.Decoder;
import java.io.IOException;
import java.lang.reflect.Type;

public class StandardApiResponseDecoder implements Decoder {

  private final ObjectMapper objectMapper;

  public StandardApiResponseDecoder(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  @Override
  public Object decode(Response response, Type type) throws IOException {
    if (response.body() == null) {
      return null;
    }

    String bodyStr = Util.toString(response.body().asReader(Util.UTF_8));

    JavaType apiResponseType =
        objectMapper
            .getTypeFactory()
            .constructParametricType(ApiResponse.class, objectMapper.constructType(type));

    ApiResponse<?> apiResponse = objectMapper.readValue(bodyStr, apiResponseType);

    if (apiResponse == null) {
      return null;
    }

    return apiResponse.getData();
  }
}
