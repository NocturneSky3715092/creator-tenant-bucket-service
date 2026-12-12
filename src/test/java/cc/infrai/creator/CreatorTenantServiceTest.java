package cc.infrai.creator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class CreatorTenantServiceTest {
    private record Call(String method, String path, Map<String, Object> body) {}

    private static final class RecordingGateway implements CreatorTenantService.Gateway {
        private final List<Call> calls = new ArrayList<>();

        @Override
        public Map<String, Object> call(String method, String path, Map<String, Object> body) {
            calls.add(new Call(method, path, body));
            if (path.equals("/v1/account/keys/create")) {
                return Map.of("id", "key_42", "key", "one-time-secret");
            }
            if (path.startsWith("/v1/storage/object/presign/")) return Map.of("url", "https://signed.example/upload");
            if (path.startsWith("/v1/storage/object/head/")) return Map.of("found", false);
            return Map.of();
        }
    }

    public static void main(String[] args) {
        provisionCreatesBucketBeforeIssuingCredential();
        offboardingKeepsDestructiveCallsTogetherAndOrdered();
        subscriberUpdateIsTenantScoped();
        missingContentUsesFoundFlag();
        System.out.println("CreatorTenantServiceTest: PASS");
    }

    private static void provisionCreatesBucketBeforeIssuingCredential() {
        RecordingGateway gateway = new RecordingGateway();
        CreatorTenantService service = new CreatorTenantService(gateway);
        CreatorTenantService.TenantAccess access = service.provisionTenant("Studio 42");

        equal("creator-studio-42", access.bucket(), "bucket name");
        equal("key_42", access.credentialId(), "credential id");
        equal(List.of(
            "/v1/storage/bucket/create",
            "/v1/account/keys/create"
        ), gateway.calls.stream().map(Call::path).toList(), "provision order");
        equal("tenant-key-Studio 42", gateway.calls.get(1).body().get("idempotency_key"), "retry identity");
    }

    private static void offboardingKeepsDestructiveCallsTogetherAndOrdered() {
        RecordingGateway gateway = new RecordingGateway();
        CreatorTenantService service = new CreatorTenantService(gateway);
        CreatorTenantService.OffboardingReceipt receipt = service.offboardTenant("Studio 42", "key_42");

        equal(true, receipt.completed(), "receipt state");
        equal(List.of(
            "DELETE /v1/storage/bucket/delete/creator-studio-42",
            "DELETE /v1/account/keys/revoke/key_42"
        ), gateway.calls.stream().map(call -> call.method() + " " + call.path()).toList(), "offboarding boundary");
    }

    private static void missingContentUsesFoundFlag() {
        RecordingGateway gateway = new RecordingGateway();
        CreatorTenantService.ObjectState state = new CreatorTenantService(gateway).inspectContent("Studio 42", "draft.mov");
        equal(false, state.found(), "missing object state");
        equal(Map.of(), state.details(), "missing object details");
    }

    private static void subscriberUpdateIsTenantScoped() {
        RecordingGateway gateway = new RecordingGateway();
        CreatorTenantService.SignedDelivery delivery = new CreatorTenantService(gateway)
            .signSubscriberUpdate("Studio 42", "subscriber-7", "weekly.json");
        equal("subscriber-updates/subscriber-7/weekly.json", delivery.objectKey(), "subscriber update key");
        equal("/v1/storage/object/presign/creator-studio-42/subscriber-updates%2Fsubscriber-7%2Fweekly.json",
            gateway.calls.get(0).path(), "subscriber update path");
    }

    private static void equal(Object expected, Object actual, String label) {
        if (!expected.equals(actual)) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }
}
