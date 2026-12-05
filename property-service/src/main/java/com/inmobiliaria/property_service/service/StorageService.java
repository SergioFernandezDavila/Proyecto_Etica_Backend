package com.inmobiliaria.property_service.service;

import java.util.Map;

public interface StorageService {
  Map<String, Object> generateUploadPolicy(
      String bucket, String objectKey, String contentType, long maxSizeBytes, int expiryMinutes);

  Map<String, Object> getObjectMetadata(String bucket, String objectKey);

  void deleteObject(String bucket, String objectKey);

  void moveObject(String bucket, String sourceKey, String destinationKey);

  String generateTemporaryUrl(String bucket, String objectKey, int expiryMinutes);

  String generatePresignedPutUrl(String bucket, String objectKey, int expiryMinutes);

  void uploadObject(
      String bucket,
      String objectKey,
      java.io.InputStream inputStream,
      long size,
      String contentType);

  void ensureBucketExists(String bucket);
}
