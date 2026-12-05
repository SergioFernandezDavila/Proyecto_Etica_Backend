package com.inmobiliaria.property_service.controller;

import com.inmobiliaria.property_service.dto.request.ConfirmUploadRequest;
import com.inmobiliaria.property_service.dto.request.GenerateUploadUrlRequest;
import com.inmobiliaria.property_service.dto.request.UpdateDocumentPermissionsRequest;
import com.inmobiliaria.property_service.dto.response.ApiResponse;
import com.inmobiliaria.property_service.dto.response.DocumentResponse;
import com.inmobiliaria.property_service.dto.response.ResponseFactory;
import com.inmobiliaria.property_service.service.DocumentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/documents")
@RequiredArgsConstructor
public class DocumentController {

  private final DocumentService documentService;
  private final ResponseFactory responseFactory;

  @PostMapping("/upload-url")
  @PreAuthorize("@perm.has('properties', 'update')")
  public ResponseEntity<ApiResponse<Map<String, String>>> generateUploadUrl(
      @Valid @RequestBody GenerateUploadUrlRequest request) {
    log.info(
        "Generating upload URL for property: {}, type: {}, file: {}",
        request.getPropertyId(),
        request.getDocumentType(),
        request.getFileName());
    Map<String, String> data = documentService.generatePresignedUploadUrl(request);
    return ResponseEntity.ok(responseFactory.success("Upload URL generated", data));
  }

  @PostMapping("/confirm")
  @PreAuthorize("@perm.has('properties', 'update')")
  public ResponseEntity<ApiResponse<DocumentResponse>> confirmUpload(
      @Valid @RequestBody ConfirmUploadRequest request) {
    log.info(
        "Confirming upload for property: {}, document: {}",
        request.getPropertyId(),
        request.getObjectKey());
    DocumentResponse data = documentService.confirmUpload(request);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(responseFactory.created("Document registered successfully", data));
  }

  @GetMapping("/property/{propertyId}")
  @PreAuthorize("@perm.has('properties', 'read')")
  public ResponseEntity<ApiResponse<List<DocumentResponse>>> getPropertyDocuments(
      @PathVariable String propertyId) {
    log.info("Fetching documents for property: {}", propertyId);
    List<DocumentResponse> data = documentService.getPropertyDocuments(propertyId);
    return ResponseEntity.ok(responseFactory.success("Documents retrieved", data));
  }

  @GetMapping("/{documentId}")
  @PreAuthorize("@perm.has('properties', 'read')")
  public ResponseEntity<ApiResponse<DocumentResponse>> getDocument(
      @PathVariable String documentId) {
    log.info("Fetching document: {}", documentId);
    DocumentResponse data = documentService.getDocument(documentId);
    return ResponseEntity.ok(responseFactory.success("Document retrieved", data));
  }

  @PatchMapping("/{documentId}/permissions")
  @PreAuthorize("@perm.has('properties', 'update')")
  public ResponseEntity<ApiResponse<DocumentResponse>> updateDocumentPermissions(
      @PathVariable String documentId,
      @Valid @RequestBody UpdateDocumentPermissionsRequest request) {
    log.info("Updating permissions for document: {}", documentId);
    DocumentResponse data =
        documentService.updateDocumentPermissions(documentId, request.getAccessPolicy());
    return ResponseEntity.ok(responseFactory.success("Document permissions updated", data));
  }

  @PostMapping("/{documentId}/refresh-url")
  @PreAuthorize("@perm.has('properties', 'read')")
  public ResponseEntity<ApiResponse<Map<String, String>>> refreshDownloadUrl(
      @PathVariable String documentId) {
    log.info("Refreshing download URL for document: {}", documentId);
    String url = documentService.generateTemporaryDownloadUrl(documentId);
    Map<String, String> data =
        Map.of(
            "temporaryDownloadUrl",
            url,
            "expiresInSeconds",
            String.valueOf(documentService.getPresignedExpirySeconds()));
    return ResponseEntity.ok(responseFactory.success("Download URL refreshed", data));
  }

  @DeleteMapping("/{documentId}")
  @PreAuthorize("@perm.has('properties', 'delete')")
  public ResponseEntity<ApiResponse<Void>> deleteDocument(@PathVariable String documentId) {
    log.info("Deleting document: {}", documentId);
    documentService.deleteDocument(documentId);
    return ResponseEntity.status(HttpStatus.NO_CONTENT)
        .body(responseFactory.deleted("Document deleted successfully"));
  }
}
