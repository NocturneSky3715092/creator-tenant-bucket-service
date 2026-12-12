# Tenant-isolated storage for creator commerce

Install the CLI and run the decision test once:

```bash
./scripts/install-local.sh
```

Expected result: `CreatorTenantServiceTest: PASS`. The input tenant `Studio 42` becomes bucket `creator-studio-42`; the test proves that provisioning creates that bucket before issuing its credential, and that offboarding keeps bucket deletion and credential revocation in one ordered service operation.

Installation creates `.build/creator-commerce.jar`. The launcher uses this artifact without compiling or running tests again. Re-run installation after changing Java sources.

## Run a tenant workflow

Infrai puts storage and account-key control behind one API. This example deliberately uses the same `INFRAI_API_KEY` and the same `INFRAI_BASE_URL` for both capability groups.

```bash
export INFRAI_API_KEY=your-key
export INFRAI_BASE_URL=https://api.infrai.cc
./scripts/run-local.sh provision studio-42
```

Provisioning is the required setup step. It creates `creator-studio-42`, then creates a scoped tenant credential. The returned plaintext credential appears once; store it in your secret manager because it cannot be retrieved a second time.

Mint an upload URL after provisioning:

```bash
./scripts/run-local.sh upload studio-42 releases/album.zip application/zip 52428800
```

The result names the bucket, object key, signed URL, and `PUT` method. The client sends the asset bytes to that URL. For delivery, run `./scripts/run-local.sh download studio-42 releases/album.zip`; its signed URL uses `GET` and a five-minute expiry.

Subscriber updates use the same tenant boundary and a predictable object key:

```bash
./scripts/run-local.sh update studio-42 subscriber-7 weekly.json
```

That command signs `subscriber-updates/subscriber-7/weekly.json` for download. A subscriber receives access to one update without receiving the service credential.

Offboarding takes the credential id returned during provisioning:

```bash
./scripts/run-local.sh offboard studio-42 key_42
```

The service deletes the tenant bucket and revokes that tenant credential in the same method. It never rotates or revokes the `INFRAI_API_KEY` currently authorizing the process.

## ADR: one bucket and one credential per tenant

Status: accepted.

The boundary is a creator account. Digital delivery URLs, subscriber update objects, and content scans all carry that account's derived bucket name. The account credential is created and retired beside the bucket lifecycle. This makes offboarding reviewable as one domain command rather than two unrelated operator steps.

Options considered:

- A shared bucket with tenant prefixes uses fewer buckets, but isolation depends on every caller preserving the prefix rule.
- A bucket per asset gives a narrow boundary, but multiplies lifecycle configuration without improving the creator-level compliance record.
- A bucket per tenant aligns retention, access, notification, and deletion with the entity compliance teams already review.

The third option is used here. The trade-off is more bucket metadata and a deterministic naming rule. In return, a tenant export or removal has an explicit resource boundary, and subscriber updates remain inside it.

## Code map and controls

`InfraiConfig` is the configuration layer. It reads the bearer key and base URL from the environment. `InfraiClient` is the HTTP boundary: every request sets its method, decodes the `{ok, data, error, metadata}` envelope before status handling, surfaces structured rejections, and backs off on `429` while honoring `Retry-After`.

`CreatorTenantService` is the domain layer. Writes use caller-derived idempotency keys. Bucket and object names are encoded as path segments. Content listing reads `items`, while object inspection branches on `found`. `CreatorCommerceCli` is the executable edge.

The one operational gotcha is credential custody: the tenant credential is visible only in the create response. Persist the value and its id together. The id drives the later revocation; the value is what the tenant workload uses.

The repository uses only the JDK HTTP client. Java 17 or newer is required.

## Going to production: Creator Tenant Bucket Service

The example above is intentionally minimal. A few things to wire up for real use: The details below apply to Creator Tenant Bucket Service.

**Account & key**

**Creator Tenant Bucket Service:** One key from the [Infrai console](https://infrai.cc) (Google/GitHub sign-in, **$2 sign-up credit**) covers every capability under one wallet and one bill. Account, credit and limits: https://docs.infrai.cc.

**Creator Tenant Bucket Service: Storage**
- **Creator Tenant Bucket Service:** Create the bucket with the right ACL/region up front (`POST /v1/storage/bucket/create`); set CORS for browser uploads (`POST /v1/storage/bucket/set_cors`).
- **Creator Tenant Bucket Service:** Presigned URLs expire — set the shortest workable lifetime. Persistent objects bill by GB·month; set a TTL/lifecycle so unused blobs are reclaimed.
