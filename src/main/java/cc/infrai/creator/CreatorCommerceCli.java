package cc.infrai.creator;

public final class CreatorCommerceCli {
    private CreatorCommerceCli() {}

    public static void main(String[] args) {
        if (args.length == 0) {
            System.err.println("Usage: provision <tenant-id> | upload <tenant-id> <object-key> <content-type> <max-bytes> | download <tenant-id> <object-key> | update <tenant-id> <subscriber-id> <edition> | offboard <tenant-id> <credential-id>");
            System.exit(2);
        }
        CreatorTenantService service = new CreatorTenantService(new InfraiClient(InfraiConfig.fromEnvironment()));
        Object result = switch (args[0]) {
            case "provision" -> service.provisionTenant(required(args, 1));
            case "upload" -> service.signUpload(required(args, 1), required(args, 2), required(args, 3),
                Long.parseLong(required(args, 4)));
            case "download" -> service.signDownload(required(args, 1), required(args, 2));
            case "update" -> service.signSubscriberUpdate(required(args, 1), required(args, 2), required(args, 3));
            case "offboard" -> service.offboardTenant(required(args, 1), required(args, 2));
            default -> throw new IllegalArgumentException("Unknown command: " + args[0]);
        };
        System.out.println(result);
    }

    private static String required(String[] args, int index) {
        if (index >= args.length || args[index].isBlank()) throw new IllegalArgumentException("Missing argument " + index);
        return args[index];
    }
}
