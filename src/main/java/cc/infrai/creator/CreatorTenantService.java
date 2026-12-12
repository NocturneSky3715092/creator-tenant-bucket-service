package cc.infrai.creator;

import java.util.List;
import java.util.Map;

public final class CreatorTenantService {
    interface Gateway {
        Map<String, Object> call(String method, String path, Map<String, Object> body);
    }

    public record TenantAccess(String tenantId, String bucket, String credentialId, String credential) {}
    public record SignedDelivery(String bucket, String objectKey, String url, String method) {}
    public record ObjectState(boolean found, Map<String, Object> details) {}
    public record OffboardingReceipt(String tenantId, String bucket, String credentialId, boolean completed) {}

    private final Gateway infrai;

    public CreatorTenantService(InfraiClient infrai) {
        this((Gateway) infrai);
    }

    CreatorTenantService(Gateway infrai) {
        this.infrai = infrai;
    }

    public TenantAccess provisionTenant(String tenantId) {
        String bucket = bucketName(tenantId);
        infrai.call("POST", "/v1/storage/bucket/create", Map.of("name", bucket));
        Map<String, Object> credential = infrai.call("POST", "/v1/account/keys/create", Map.of(
            "name", "creator-" + tenantId,
            "scopes", List.of("storage"),
            "idempotency_key", "tenant-key-" + tenantId
        ));
        return new TenantAccess(tenantId, bucket, text(credential, "id"), text(credential, "key"));
    }

    public SignedDelivery signUpload(String tenantId, String objectKey, String contentType, long maxBytes) {
        return presign(tenantId, objectKey, Map.of(
            "op", "put",
            "expires_seconds", 600,
            "content_type", contentType,
            "max_bytes", maxBytes,
            "idempotency_key", "upload-" + tenantId + "-" + objectKey
        ), "PUT");
    }

    public SignedDelivery signDownload(String tenantId, String objectKey) {
        return presign(tenantId, objectKey, Map.of(
            "op", "get",
            "expires_seconds", 300,
            "response_disposition", "attachment"
        ), "GET");
    }

    public SignedDelivery signSubscriberUpdate(String tenantId, String subscriberId, String edition) {
        String objectKey = "subscriber-updates/" + subscriberId + "/" + edition;
        return signDownload(tenantId, objectKey);
    }

    public List<Object> pendingContent(String tenantId) {
        Map<String, Object> data = infrai.call("GET",
            "/v1/storage/object/list/" + InfraiClient.segment(bucketName(tenantId)), null);
        return List.copyOf(InfraiClient.array(data.get("items"), "items"));
    }

    public ObjectState inspectContent(String tenantId, String objectKey) {
        Map<String, Object> data = infrai.call("GET", "/v1/storage/object/head/"
            + InfraiClient.segment(bucketName(tenantId)) + "/" + InfraiClient.segment(objectKey), null);
        boolean found = Boolean.TRUE.equals(data.get("found"));
        return new ObjectState(found, found ? data : Map.of());
    }

    public OffboardingReceipt offboardTenant(String tenantId, String credentialId) {
        String bucket = bucketName(tenantId);
        infrai.call("DELETE", "/v1/storage/bucket/delete/" + InfraiClient.segment(bucket), null);
        infrai.call("DELETE", "/v1/account/keys/revoke/" + InfraiClient.segment(credentialId), null);
        return new OffboardingReceipt(tenantId, bucket, credentialId, true);
    }

    private SignedDelivery presign(String tenantId, String objectKey, Map<String, Object> body, String method) {
        String bucket = bucketName(tenantId);
        Map<String, Object> data = infrai.call("POST", "/v1/storage/object/presign/"
            + InfraiClient.segment(bucket) + "/" + InfraiClient.segment(objectKey), body);
        return new SignedDelivery(bucket, objectKey, text(data, "url"), method);
    }

    static String bucketName(String tenantId) {
        String normalized = tenantId.toLowerCase().replaceAll("[^a-z0-9-]", "-").replaceAll("-+", "-");
        normalized = normalized.replaceAll("^-|-$", "");
        if (normalized.isBlank()) throw new IllegalArgumentException("tenantId must contain a letter or digit");
        return "creator-" + normalized;
    }

    private static String text(Map<String, Object> data, String field) {
        Object value = data.get(field);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("Response field '" + field + "' must be text");
        }
        return text;
    }
}
